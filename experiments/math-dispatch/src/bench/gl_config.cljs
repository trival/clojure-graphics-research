(ns bench.gl-config
  "Values defined outside the #gl forms of bench.gl-annot.")

(def gravity "Constant acceleration, vec3." (js/Float64Array.of 0 -9.81 0))
(def stiffness "Spring constant towards the anchor, f32." 4)
