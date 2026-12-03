(ns bench.cpu-check
  "Smoke test of the #gl prototype: prints results to compare by hand.
  Expected: mix [1.5 2 2.5], pos [0.1 9.9019 0], vel [1 -0.981 0], len2 12,
  untyped [2 4 6], in-place [2 1 2] returning its target (same? true),
  self-ref [6 12 18]; compiling prints one warning for the untyped `a`."
  (:require [bench.disp-cpu])
  (:require-macros [bench.cpu :refer [gl]]))

(defn mix! [out a b t]
  #gl (=! out (+ (* ^vec3 a (- 1 ^f32 t)) (* ^vec3 b t))))

(defn step! [pos vel dt]
  (gl (+! ^vec3 vel (* (vec3 0 -9.81 0) ^f32 dt))
      (+! ^vec3 pos (* vel dt))))

(defn len2 [v] #gl (let [w (* ^vec3 v 2)] (dot w w)))

(defn untyped! [out a s] #gl ^:fallback (=! out (* a ^f32 s)))

(defn in-place!
  "((v + a + b) * s) - a, each step stored in v."
  [v a b s]
  #gl ^{:vec3 [v a b] :f32 [s]}
  (do (+! v a b)
      (*! v s)
      (-! v a)))

(defn self-ref!
  "v * (v . (1 1 1)): the operand reads every component of the target."
  [v]
  #gl (*! ^vec3 v (dot v (vec3 1 1 1))))

(let [o (js/Float64Array. 3)
      p (js/Float64Array.of 0 10 0) v (js/Float64Array.of 1 0 0)
      w (js/Float64Array.of 1 0 0)]
  (mix! o (js/Float64Array.of 1 2 3) (js/Float64Array.of 3 2 1) 0.25)
  (step! p v 0.1)
  (js/console.log "mix" (vec o) "pos" (vec p) "vel" (vec v)
                  "len2" (len2 (js/Float64Array.of 1 1 1))
                  "untyped" (vec (untyped! (js/Float64Array. 3) (js/Float64Array.of 1 2 3) 2)))
  (js/console.log "in-place" (vec (in-place! w (js/Float64Array.of 0 1 0) (js/Float64Array.of 0 0 1) 2))
                  "same?" (identical? w (in-place! w (js/Float64Array. 3) (js/Float64Array. 3) 1))
                  "self-ref" (vec (self-ref! (js/Float64Array.of 1 2 3)))))
