(ns probe.reg
  "Probe: does compile-time state in a squint macro namespace survive
  across files, compile invocations and watch rebuilds?")

(defonce loads (atom 0))
(swap! loads inc)

(defonce registry (atom {}))

(defn- st [env]
  (let [s (:ns-state env)] (if (map? s) s @s)))

(defmacro defv
  "def that records its :tag in the macro registry."
  [sym val]
  (swap! registry assoc (str (:current (st &env)) "/" sym) (some-> sym meta :tag str))
  `(def ~sym ~val))

(defmacro lookup
  "Expands to a string with what the registry and &env know about sym."
  [sym]
  (pr-str {:loads @loads
           :registry @registry
           :current (:current (st &env))
           :env-keys (keys &env)}))

(defmacro ns-state-of
  "Dump ns-state entry for a fully qualified var."
  [ns-sym var-sym]
  (pr-str {:ns-keys (keys (st &env)) :entry (get-in (st &env) [ns-sym var-sym])}))
