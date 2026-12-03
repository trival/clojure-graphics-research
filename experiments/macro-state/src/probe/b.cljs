(ns probe.b
  (:require [probe.a :as a])
  (:require-macros [probe.reg :refer [lookup ns-state-of]]))

(def info (lookup a/gravity))
(def st (ns-state-of probe.a plain-hinted))
(js/console.log info)
(js/console.log st)

(def ^vec3 local-hinted [1 2 3])
(defn ^vec3 local-fn [^vec3 v] v)
(js/console.log (ns-state-of probe.b local-hinted))
(js/console.log (ns-state-of probe.b local-fn))
(def ^vec3 call-hinted (local-fn [1 2 3]))
(js/console.log (ns-state-of probe.b call-hinted))
