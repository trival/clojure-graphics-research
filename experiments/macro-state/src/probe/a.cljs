(ns probe.a
  (:require-macros [probe.reg :refer [defv]]))

(defv ^vec3 gravity [0 -9.81 0])
(def ^vec3 plain-hinted [1 2 3])
