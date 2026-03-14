(ns drift-watch.models
  "Data structures and constructors for Model, Snapshot, and Alert.")

(defn create-model
  "Create a new model map with baseline distribution and metadata."
  [{:keys [name description features baseline-distribution thresholds]}]
  (let [now (System/currentTimeMillis)]
    {:id (str (java.util.UUID/randomUUID))
     :name name
     :description (or description "")
     :features (or features [])
     :baseline-distribution baseline-distribution
     :thresholds (merge {:psi-low 0.1
                         :psi-medium 0.25}
                        (or thresholds {}))
     :created-at now
     :updated-at now}))

(defn create-snapshot
  "Create a monitoring snapshot with a new distribution."
  [model-id distribution]
  (let [now (System/currentTimeMillis)]
    {:id (str (java.util.UUID/randomUUID))
     :model-id model-id
     :distribution distribution
     :created-at now}))

(defn create-alert
  "Create a drift alert."
  [model-id level psi-value kl-value message]
  (let [now (System/currentTimeMillis)]
    {:id (str (java.util.UUID/randomUUID))
     :model-id model-id
     :level level
     :psi psi-value
     :kl-divergence kl-value
     :message message
     :created-at now}))
