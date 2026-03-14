(ns drift-watch.services
  "ModelService, DriftService, AlertService — in-memory storage with atoms."
  (:require [drift-watch.models :as models]
            [drift-watch.stats :as stats]
            [drift-watch.clients :as clients]))

;; ---- In-memory state ----

(def models-store (atom {}))
(def snapshots-store (atom {}))
(def alerts-store (atom {}))

(defn reset-stores!
  "Reset all stores. Useful for testing."
  []
  (reset! models-store {})
  (reset! snapshots-store {})
  (reset! alerts-store {}))

;; ---- ModelService ----

(defn register-model
  "Register a new model with baseline distribution."
  [params]
  (let [model (models/create-model params)]
    (swap! models-store assoc (:id model) model)
    model))

(defn list-models
  "List all registered models."
  []
  (vals @models-store))

(defn get-model
  "Get a model by ID."
  [id]
  (get @models-store id))

(defn delete-model
  "Delete a model and its associated snapshots and alerts."
  [id]
  (when (get @models-store id)
    (swap! models-store dissoc id)
    (swap! snapshots-store
           (fn [store]
             (into {} (remove (fn [[_ s]] (= (:model-id s) id)) store))))
    (swap! alerts-store
           (fn [store]
             (into {} (remove (fn [[_ a]] (= (:model-id a) id)) store))))
    true))

(defn update-thresholds
  "Update alert thresholds for a model."
  [id thresholds]
  (when (get @models-store id)
    (swap! models-store update id
           (fn [model]
             (-> model
                 (update :thresholds merge thresholds)
                 (assoc :updated-at (System/currentTimeMillis)))))
    (get @models-store id)))

;; ---- SnapshotService ----

(defn add-snapshot
  "Add a monitoring snapshot (new distribution data) for a model."
  [model-id distribution]
  (when (get @models-store model-id)
    (let [snapshot (models/create-snapshot model-id distribution)]
      (swap! snapshots-store assoc (:id snapshot) snapshot)
      snapshot)))

(defn list-snapshots
  "List all snapshots for a model, sorted by creation time."
  [model-id]
  (->> (vals @snapshots-store)
       (filter #(= (:model-id %) model-id))
       (sort-by :created-at)))

;; ---- DriftService ----

(defn detect-drift
  "Run drift detection for a model against baseline.
   Uses the latest snapshot or provided distribution."
  [model-id & {:keys [distribution]}]
  (when-let [model (get @models-store model-id)]
    (let [baseline (:baseline-distribution model)
          actual (or distribution
                     (:distribution (last (list-snapshots model-id))))
          _ (when (nil? actual)
              (throw (ex-info "No snapshot or distribution available" {:model-id model-id})))]
      (let [norm-baseline (stats/normalize-distribution baseline)
            norm-actual (stats/normalize-distribution actual)
            psi-value (stats/psi norm-baseline norm-actual)
            kl-value (stats/kl-divergence norm-baseline norm-actual)
            level (stats/classify-drift psi-value)
            analysis (clients/analyze-drift (:name model) psi-value kl-value)
            alert (when (not= level "low")
                    (let [a (models/create-alert model-id level psi-value kl-value
                                                  (:analysis analysis))]
                      (swap! alerts-store assoc (:id a) a)
                      a))]
        {:psi psi-value
         :kl-divergence kl-value
         :drift-level level
         :analysis analysis
         :alert alert}))))

;; ---- AlertService ----

(defn list-alerts
  "List all alerts for a model, sorted by creation time."
  [model-id]
  (->> (vals @alerts-store)
       (filter #(= (:model-id %) model-id))
       (sort-by :created-at)))

;; ---- Stats ----

(defn global-stats
  "Return global statistics across all models."
  []
  (let [all-models (vals @models-store)
        all-snapshots (vals @snapshots-store)
        all-alerts (vals @alerts-store)]
    {:total-models (count all-models)
     :total-snapshots (count all-snapshots)
     :total-alerts (count all-alerts)
     :alerts-by-level (frequencies (map :level all-alerts))
     :models-with-alerts (count (distinct (map :model-id all-alerts)))}))
