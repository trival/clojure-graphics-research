(ns bench.gl-annot
  "Probe: ways to annotate values from outside a #gl form.
  All four steps compute the same thing; the check at the bottom prints one
  result per style, which must be equal. Compiling prints no warnings."
  (:require [bench.disp-cpu]
            [bench.gl-config :as cfg])
  (:require-macros [bench.cpu :refer [gl]]))

;; A: hint on any one occurrence; it applies to every occurrence in the form.
(defn step-a! [p v anchor wind drag dt]
  #gl (do (+! ^vec3 v (* (+ ^vec3 cfg/gravity
                             ^vec3 wind
                             (* (- ^vec3 anchor ^vec3 p) ^f32 cfg/stiffness)
                             (* v (- 0 ^f32 drag)))
                          ^f32 dt))
          (+! p (* v dt))))

;; B: one declaration on the form, body stays clean.
(defn step-b! [p v anchor wind drag dt]
  #gl ^{:vec3 [p v anchor wind cfg/gravity]
        :f32  [drag dt cfg/stiffness]}
  (do (+! v (* (+ cfg/gravity
                  wind
                  (* (- anchor p) cfg/stiffness)
                  (* v (- 0 drag)))
               dt))
      (+! p (* v dt))))

;; C: the fn inside the form, so parameter hints are visible;
;; values from elsewhere declared on the form.
(def step-c!
  #gl ^{:vec3 [cfg/gravity] :f32 [cfg/stiffness]}
  (fn [^vec3 p ^vec3 v ^vec3 anchor ^vec3 wind ^f32 drag ^f32 dt]
    (+! v (* (+ cfg/gravity wind (* (- anchor p) cfg/stiffness) (* v (- 0 drag)))
             dt))
    (+! p (* v dt))))

;; D: rebinding at the top of a let, typed by the value's hint.
(defn spring-len2 [p anchor]
  #gl (let [p ^vec3 p a ^vec3 anchor d (- a p)] (dot d d)))

(defn- run [step!]
  (let [p (js/Float64Array.of 0 10 0) v (js/Float64Array.of 1 0 0)
        anchor (js/Float64Array.of 0 12 0) wind (js/Float64Array.of 0.5 0 0)]
    (dotimes [_ 3] (step! p v anchor wind 0.1 (/ 1 60)))
    [(vec p) (vec v)]))

(js/console.log "A" (pr-str (run step-a!)))
(js/console.log "B" (pr-str (run step-b!)))
(js/console.log "C" (pr-str (run step-c!)))
(js/console.log "D" (spring-len2 (js/Float64Array.of 0 10 0) (js/Float64Array.of 0 12 0)))
