(ns bench.cpu
  "`#gl` / `(gl …)` prototype: bare operators for CPU code (the render loop).
  The GPU counterpart, `#gsl`, is not prototyped.

  Every vector value is split at compile time into one scalar JS expression per
  component (scalar replacement), so a typed body allocates nothing and calls
  nothing. Vectors are Float64Array storage at the boundary: inputs are read
  with `aget`, results are written by the statement forms

    (=! out expr)     out = expr
    (+! v a b …)      v = v + a + b …   (likewise -! and *!)

  In-place operators store the result in their first operand, which must be
  vector storage (an f32 target is a compile error). The last statement of
  the form evaluates to its target.

  Types: `^f32` / `^vec2` / `^vec3` / `^vec4` hints on any occurrence of a
  symbol apply to all its occurrences in the form; or declared on the form,
  `#gl ^{:vec3 [p v] :f32 [dt]} (do …)`; or as parameter hints of a
  `#gl (fn [^vec3 p …] …)`. `(vec3 x y z)`, number literals and `let` are
  inferred. Operators: + - * (variadic), dot.

  Every symbol must have a type: an untyped symbol, an unknown type name
  (`^vec33`) or two different types for one symbol is a compile error naming
  the form's line. `#gl ^:fallback (…)` opts in to runtime dispatch instead:
  untyped operands then compile to calls into the CPU-only generic namespace
  `bench.disp-cpu`, with a warning per symbol and form."
  (:require [clojure.walk :as w]))

(def ^:private vec-n {:vec2 2 :vec3 3 :vec4 4})

(def ^:private types #{:f32 :vec2 :vec3 :vec4})

(def ^:private binds
  "Scalar temporaries [sym expr] collected while compiling one form."
  (atom []))

(def ^:private ctx
  "The form being compiled: {:line n :fallback? bool :untyped #{sym}}."
  (atom {}))

(defn- fail [msg]
  (throw (ex-info (str "#gl" (some->> (:line @ctx) (str " at line ")) ": " msg) {})))

(defn- add-type
  "Adds sym -> t to types, failing on an unknown type or a conflict."
  [acc s t]
  (when-not (types t)
    (fail (str "unknown type `" (name t) "` on `" s "`; known: f32 vec2 vec3 vec4")))
  (when-let [t0 (get acc s)]
    (when (not= t0 t)
      (fail (str "`" s "` has two types, " (name t0) " and " (name t)))))
  (assoc acc s t))

(defn- tmp! [prefix e]
  (let [s (gensym prefix)]
    (swap! binds conj s e)
    s))

(defn- atomic? [e]
  (or (symbol? e) (number? e)
      (and (seq? e) (= 'aget (first e)) (symbol? (second e)) (number? (nth e 2)))))

(defn- atomize [e] (if (atomic? e) e (tmp! "s" e)))

(defn- collect-hints [form]
  (let [hints (atom {})]
    (w/postwalk (fn [x]
                  (when-let [t (and (symbol? x) (some-> x meta :tag name keyword))]
                    (swap! hints add-type (with-meta x nil) t))
                  x)
                form)
    @hints))

(defn- scalar [e] {:t :f32 :e e})
(defn- vect [t cs] {:t t :c (vec cs)})
(defn- unknown [e] {:t :unknown :e e})

(defn- runtime-value
  "A compiled value as a runtime JS value (allocates for vectors)."
  [{:keys [t e c]}]
  (if (vec-n t) (apply list 'js/Float64Array.of c) e))

(defn- js-op [op a b] (list 'js* (str "(~{} " op " ~{})") a b))

(def ^:private fallback {'+ 'bench.disp-cpu/add '- 'bench.disp-cpu/sub
                         '* 'bench.disp-cpu/mul 'dot 'bench.disp-cpu/dot})

(declare compile-expr)

(defn- binary [op a b]
  (let [{ta :t} a {tb :t} b
        na (vec-n ta) nb (vec-n tb)]
    (cond
      (or (= ta :unknown) (= tb :unknown))
      (unknown (list (fallback op) (runtime-value a) (runtime-value b)))

      (= op 'dot)
      (if (and na (= ta tb))
        (scalar (reduce #(js-op "+" %1 %2) (map #(js-op "*" %1 %2) (:c a) (:c b))))
        (throw (ex-info (str "dot needs two equal vectors, got " (name ta) " and " (name tb)) {})))

      (and (= ta :f32) (= tb :f32)) (scalar (js-op (str op) (:e a) (:e b)))

      (and na (= ta tb)) (vect ta (map #(js-op (str op) %1 %2) (:c a) (:c b)))

      (and na (= tb :f32))
      (let [s (atomize (:e b))] (vect ta (map #(js-op (str op) % s) (:c a))))

      (and nb (= ta :f32))
      (let [s (atomize (:e a))] (vect tb (map #(js-op (str op) s %) (:c b))))

      :else (throw (ex-info (str "no " op " for " (name ta) " and " (name tb)) {})))))

(defn- compile-let [bindings body env]
  (let [env (reduce (fn [env [s e]]
                      (let [r (compile-expr e env)
                            r (case (:t r)
                                :f32 (scalar (atomize (:e r)))
                                :unknown (unknown (tmp! (str s "_") (:e r)))
                                (vect (:t r) (map atomize (:c r))))]
                        (assoc env (with-meta s nil) r)))
                    env (partition 2 bindings))]
    (compile-expr body env)))

(defn compile-expr
  "Compiles form under env {sym compiled-value} to {:t :f32|:vecN|:unknown ...}."
  [form env]
  (cond
    (number? form) (scalar form)

    (symbol? form)
    (let [s (with-meta form nil)]
      (or (get env s)
          (do (swap! ctx update :untyped conj s)
              (unknown s))))

    (and (seq? form) (= 'let (first form))) (compile-let (second form) (nth form 2) env)

    (and (seq? form) (#{'vec2 'vec3 'vec4} (first form)))
    (vect (keyword (name (first form)))
          (map #(:e (compile-expr % env)) (rest form)))

    (and (seq? form) (#{'+ '- '* 'dot} (first form)))
    (let [[a & more] (map #(compile-expr % env) (rest form))]
      (reduce #(binary (first form) %1 %2) a more))

    :else (fail (str "unsupported form " (pr-str form)))))

(def ^:private in-place
  "In-place operator -> the operator it applies, target first."
  {'+! '+ '-! '- '*! '*})

(defn- check-target [op target env]
  (when-not (symbol? target)
    (fail (str op " target must be a symbol naming vector storage, got " (pr-str target))))
  (when (= :f32 (:t (get env (with-meta target nil))))
    (fail (str op " target `" target "` is f32; "
               "numbers cannot be changed in place, the target must be vector storage"))))

(defn- compile-stmt
  "Compiles one statement to a seq of forms. `last?` makes an in-place
  statement evaluate to its target."
  [form env last?]
  (let [[op target & args] form]
    (cond
      (or (= op '=!) (in-place op))
      (let [_ (when (in-place op) (check-target op target env))
            expr (if (= op '=!) (first args) (list* (in-place op) target args))
            r (compile-expr expr env)
            ;; copy first when the target is read by an operand, e.g.
            ;; (*! v (dot v w)) or (=! v (* v s))
            self-ref? (some #{target} (tree-seq coll? seq args))
            out (if (= :unknown (:t r))
                  [(list 'bench.disp-cpu/assign! target (:e r))]
                  (let [cs (cond->> (:c r) self-ref? (mapv atomize))]
                    (vec (map-indexed (fn [i c] (list 'aset target i c)) cs))))]
        (cond-> out (and last? (in-place op)) (conj target)))

      :else [(runtime-value (compile-expr form env))])))

(defn- declared-types
  "Types declared as metadata on the whole form:
  `#gl ^{:vec3 [p v] :f32 [dt]} (do …)` -> {p :vec3, v :vec3, dt :f32}."
  [form]
  (reduce (fn [acc [k syms]]
            (cond
              (#{:line :column :end-line :end-column :file :fallback} k) acc
              (types k) (reduce #(add-type %1 (with-meta %2 nil) k) acc syms)
              :else (fail (str "unknown type `" (name k) "` in the form's declaration; "
                               "known: f32 vec2 vec3 vec4"))))
          {} (meta form)))

(declare compile-body)

(defn- report-untyped!
  "Fails on untyped symbols, or warns when the form opted into fallback."
  []
  (let [{:keys [untyped fallback? line]} @ctx]
    (when (seq untyped)
      (let [names (apply str (interpose ", " (map #(str "`" % "`") (sort-by str untyped))))]
        (if fallback?
          (println (str "WARNING #gl at line " line ": " names " untyped, runtime dispatch"))
          (fail (str "no type for " names ". Hint one occurrence (^vec3 a), "
                     "declare it on the form (#gl ^{:vec3 [a]} …), "
                     "or opt into runtime dispatch (#gl ^:fallback …)")))))))

(defn compile-form
  "Compiles a whole #gl form to plain code. `(fn [params] body…)` compiles
  the body and keeps the fn, so parameter hints type the body."
  [form]
  (reset! ctx {:line (:line (meta form)) :fallback? (boolean (:fallback (meta form)))
               :untyped #{}})
  (let [out (if (and (seq? form) (= 'fn (first form)))
              (let [[_ & more] form
                    [nm more] (if (symbol? (first more)) [(first more) (rest more)] [nil more])
                    [params & body] more
                    declared (reduce-kv add-type (declared-types form) (collect-hints params))
                    compiled (compile-body (cons 'do body) declared)]
                (if nm `(fn ~nm ~params ~compiled) `(fn ~params ~compiled)))
              (compile-body form (declared-types form)))]
    (report-untyped!)
    out))

(defn- compile-body
  "Compiles a #gl body; `declared` are types from outside the body."
  [form declared]
  (let [hints (reduce-kv add-type declared (collect-hints form))
        env (into {} (map (fn [[s t]]
                            [s (if-let [n (vec-n t)]
                                 (vect t (map #(list 'aget s %) (range n)))
                                 (scalar s))])
                          hints))
        stmts (if (and (seq? form) (= 'do (first form))) (rest form) [form])
        ;; temporaries are scoped per statement: a statement may read what
        ;; the previous one wrote
        n (count stmts)
        compiled (doall (map-indexed
                         (fn [i stmt]
                           (reset! binds [])
                           (let [out (doall (compile-stmt stmt env (= i (dec n))))]
                             (if (seq @binds) `(let ~(vec @binds) ~@out) `(do ~@out))))
                         stmts))]
    `(do ~@compiled)))

(defmacro gl
  "Compiles the body as #gl code; see the namespace docstring."
  [& body]
  (let [form (if (next body) (cons 'do body) (first body))]
    (compile-form (vary-meta form assoc :line (:line (meta &form))))))
