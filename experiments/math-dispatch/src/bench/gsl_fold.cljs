(ns bench.gsl-fold
  "Probe: CPU values inside a #gsl expression. Generic dispatch (strategy B)
  computes CPU-only subtrees on the CPU at shader build time; a CPU value is
  lifted to a literal node only where it first meets a shader symbol. The
  printer emits each literal as a module-scope WGSL `const`."
  (:require [bench.types :refer [Vec3 Expr sym]]
            [bench.disp-b])
  (:require-macros [bench.macros :refer [with-ops]]))

(defn- wgsl-num
  "An f32 literal; WGSL reads `3` as an abstract int, so keep a decimal point."
  [n]
  (let [s (str n)] (if (re-find #"[.e]" s) s (str s ".0"))))

(defn- wgsl-lit [v]
  (if (number? v)
    (wgsl-num v)
    (str "vec3f(" (wgsl-num (.-x v)) ", " (wgsl-num (.-y v)) ", " (wgsl-num (.-z v)) ")")))

(defn emit
  "WGSL for expression e: [const-declarations expression-string]."
  [e]
  (let [consts (atom [])
        walk (fn walk [e]
               (case (.-op e)
                 "sym" (first (.-args e))
                 "lit" (let [n (str "c" (count @consts))]
                         (swap! consts conj (str "const " n ": " (.-type e) " = "
                                                 (wgsl-lit (first (.-args e))) ";"))
                         n)
                 (str "(" (walk (first (.-args e))) " " (.-op e) " "
                      (walk (second (.-args e))) ")")))
        body (walk e)]
    [@consts body]))

(def gravity (Vec3. 0 -9.81 0))
(def drag 0.1)

(def pos (sym "pos" "vec3f"))
(def t (sym "t" "f32"))

;; CPU subtree (* gravity (+ 1 drag)) folds to one vec3 before meeting `t`.
(def e1 (with-ops bench.disp-b (+ pos (* (* gravity (+ 1 drag)) t))))

;; Variadic folds left: (+ pos 1 2) is ((pos + 1) + 2), so 1 and 2 never meet.
(def e2 (with-ops bench.disp-b (+ pos 1 2)))
(def e3 (with-ops bench.disp-b (+ pos (+ 1 2))))

;; No shader symbol at all: a plain CPU value.
(def e4 (with-ops bench.disp-b (* gravity (+ 1 drag))))

(doseq [[n e] [["e1" e1] ["e2" e2] ["e3" e3]]]
  (let [[cs body] (emit e)]
    (js/console.log (str "// " n "\n" (apply str (map #(str % "\n") cs)) "let r = " body ";"))))
(js/console.log "// e4 is CPU:" (instance? Expr e4) (.-x e4) (.-y e4) (.-z e4))
