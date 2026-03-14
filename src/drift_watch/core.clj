(ns drift-watch.core
  "Main app, Ring handler, routes."
  (:require [compojure.core :refer [defroutes GET POST PUT DELETE context]]
            [compojure.route :as route]
            [ring.adapter.jetty :as jetty]
            [ring.middleware.json :refer [wrap-json-body wrap-json-response]]
            [ring.util.response :as resp]
            [drift-watch.services :as svc])
  (:gen-class))

;; ---- Helpers ----

(defn json-ok
  "Return a 200 JSON response with data wrapper."
  ([data]
   (resp/response {:data data}))
  ([data count-val]
   (resp/response {:data data :count count-val})))

(defn json-created
  "Return a 201 JSON response."
  [data]
  (-> (resp/response {:data data})
      (resp/status 201)))

(defn json-error
  "Return an error JSON response."
  [status message]
  (-> (resp/response {:error {:message message}})
      (resp/status status)))

(defn json-no-content
  "Return a 204 No Content response."
  []
  (-> (resp/response nil)
      (resp/status 204)))

;; ---- Route Handlers ----

(defn health-handler [_]
  (resp/response {:status "ok" :service "drift-watch" :version "0.1.0"}))

(defn register-model-handler [req]
  (let [body (:body req)
        name-val (get body "name")
        description (get body "description")
        features (get body "features")
        baseline (get body "baseline_distribution")
        thresholds (get body "thresholds")]
    (if (or (nil? name-val) (nil? baseline))
      (json-error 400 "name and baseline_distribution are required")
      (let [thresh-map (when thresholds
                         (into {} (map (fn [[k v]] [(keyword k) v]) thresholds)))
            model (svc/register-model {:name name-val
                                       :description description
                                       :features features
                                       :baseline-distribution baseline
                                       :thresholds thresh-map})]
        (json-created model)))))

(defn list-models-handler [_]
  (let [models (svc/list-models)]
    (json-ok models (count models))))

(defn get-model-handler [req]
  (let [id (get-in req [:params :id])
        model (svc/get-model id)]
    (if model
      (json-ok model)
      (json-error 404 (str "Model not found: " id)))))

(defn delete-model-handler [req]
  (let [id (get-in req [:params :id])]
    (if (svc/delete-model id)
      (json-no-content)
      (json-error 404 (str "Model not found: " id)))))

(defn add-snapshot-handler [req]
  (let [id (get-in req [:params :id])
        body (:body req)
        distribution (get body "distribution")]
    (if (nil? distribution)
      (json-error 400 "distribution is required")
      (if-let [snapshot (svc/add-snapshot id distribution)]
        (json-created snapshot)
        (json-error 404 (str "Model not found: " id))))))

(defn list-snapshots-handler [req]
  (let [id (get-in req [:params :id])]
    (if (svc/get-model id)
      (let [snapshots (svc/list-snapshots id)]
        (json-ok snapshots (count snapshots)))
      (json-error 404 (str "Model not found: " id)))))

(defn detect-drift-handler [req]
  (let [id (get-in req [:params :id])
        body (:body req)
        distribution (get body "distribution")]
    (if (svc/get-model id)
      (try
        (let [result (svc/detect-drift id :distribution distribution)]
          (json-ok result))
        (catch clojure.lang.ExceptionInfo e
          (json-error 400 (.getMessage e))))
      (json-error 404 (str "Model not found: " id)))))

(defn list-alerts-handler [req]
  (let [id (get-in req [:params :id])]
    (if (svc/get-model id)
      (let [alerts (svc/list-alerts id)]
        (json-ok alerts (count alerts)))
      (json-error 404 (str "Model not found: " id)))))

(defn update-thresholds-handler [req]
  (let [id (get-in req [:params :id])
        body (:body req)
        thresholds (when body
                     (into {} (map (fn [[k v]] [(keyword k) v]) body)))]
    (if (nil? thresholds)
      (json-error 400 "Thresholds are required")
      (if-let [model (svc/update-thresholds id thresholds)]
        (json-ok model)
        (json-error 404 (str "Model not found: " id))))))

(defn stats-handler [_]
  (json-ok (svc/global-stats)))

;; ---- Routes ----

(defroutes app-routes
  (GET "/health" [] health-handler)
  (context "/api" []
    (POST "/models" [] register-model-handler)
    (GET "/models" [] list-models-handler)
    (GET "/models/:id" [] get-model-handler)
    (DELETE "/models/:id" [] delete-model-handler)
    (POST "/models/:id/snapshots" [] add-snapshot-handler)
    (GET "/models/:id/snapshots" [] list-snapshots-handler)
    (POST "/models/:id/detect" [] detect-drift-handler)
    (GET "/models/:id/alerts" [] list-alerts-handler)
    (PUT "/models/:id/thresholds" [] update-thresholds-handler)
    (GET "/stats" [] stats-handler))
  (route/not-found (resp/content-type
                     {:status 404
                      :body "{\"error\":{\"message\":\"Not found\"}}"}
                     "application/json")))

;; ---- Middleware ----

(def app
  (-> app-routes
      (wrap-json-body)
      (wrap-json-response {:pretty true})))

;; ---- Main ----

(defn -main
  "Start the DriftWatch server."
  [& _args]
  (let [port (Integer/parseInt (or (System/getenv "PORT") "8080"))]
    (println (str "DriftWatch starting on port " port "..."))
    (jetty/run-jetty app {:port port :join? true})))
