(ns drift-watch.core-test
  (:require [clojure.test :refer :all]
            [drift-watch.stats :as stats]
            [drift-watch.models :as models]
            [drift-watch.services :as svc]
            [drift-watch.clients :as clients]
            [drift-watch.core :as core]
            [clojure.data.json :as json]
            [ring.mock.request :as mock]))

;; ---- Test Fixtures ----

(defn reset-fixture [f]
  (svc/reset-stores!)
  (f)
  (svc/reset-stores!))

(use-fixtures :each reset-fixture)

;; ---- Helper ----

(defn parse-body [response]
  (let [body (:body response)]
    (if (string? body)
      (json/read-str body :key-fn keyword)
      body)))

(defn post-json [uri body]
  (-> (mock/request :post uri)
      (mock/content-type "application/json")
      (mock/body (json/write-str body))
      core/app
      (update :body (fn [b] (if (string? b) (json/read-str b) b)))))

(defn get-json [uri]
  (-> (mock/request :get uri)
      core/app
      (update :body (fn [b] (if (string? b) (json/read-str b) b)))))

(defn put-json [uri body]
  (-> (mock/request :put uri)
      (mock/content-type "application/json")
      (mock/body (json/write-str body))
      core/app
      (update :body (fn [b] (if (string? b) (json/read-str b) b)))))

(defn delete-req [uri]
  (-> (mock/request :delete uri)
      core/app))

(def sample-baseline [0.2 0.3 0.25 0.15 0.1])
(def similar-dist    [0.21 0.29 0.26 0.14 0.1])
(def drifted-dist    [0.05 0.1 0.15 0.3 0.4])
(def moderate-dist   [0.12 0.22 0.3 0.2 0.16])

;; ==== Stats Tests ====

(deftest test-psi-identical-distributions
  (testing "PSI of identical distributions is 0"
    (let [dist [0.2 0.3 0.25 0.15 0.1]
          result (stats/psi dist dist)]
      (is (< result 1e-8)))))

(deftest test-psi-different-distributions
  (testing "PSI of different distributions is positive"
    (let [result (stats/psi sample-baseline drifted-dist)]
      (is (> result 0.0))
      (is (number? result)))))

(deftest test-psi-moderate-drift
  (testing "PSI of moderately different distributions is in expected range"
    (let [result (stats/psi sample-baseline moderate-dist)]
      (is (> result 0.0)))))

(deftest test-kl-divergence-identical
  (testing "KL divergence of identical distributions is 0"
    (let [dist [0.2 0.3 0.25 0.15 0.1]
          result (stats/kl-divergence dist dist)]
      (is (< result 1e-8)))))

(deftest test-kl-divergence-different
  (testing "KL divergence of different distributions is positive"
    (let [result (stats/kl-divergence sample-baseline drifted-dist)]
      (is (> result 0.0)))))

(deftest test-classify-drift-low
  (testing "Classify low drift"
    (is (= "low" (stats/classify-drift 0.05)))))

(deftest test-classify-drift-medium
  (testing "Classify medium drift"
    (is (= "medium" (stats/classify-drift 0.15)))))

(deftest test-classify-drift-high
  (testing "Classify high drift"
    (is (= "high" (stats/classify-drift 0.5)))))

(deftest test-classify-drift-nil
  (testing "Classify nil drift"
    (is (= "unknown" (stats/classify-drift nil)))))

(deftest test-normalize-distribution
  (testing "Normalize distribution sums to 1.0"
    (let [dist [10 20 30 40]
          norm (stats/normalize-distribution dist)
          total (reduce + norm)]
      (is (< (Math/abs (- 1.0 total)) 1e-8)))))

;; ==== Model Tests ====

(deftest test-create-model
  (testing "Create model has required fields"
    (let [model (models/create-model {:name "test-model"
                                       :description "A test model"
                                       :features ["f1" "f2"]
                                       :baseline-distribution [0.5 0.5]})]
      (is (some? (:id model)))
      (is (= "test-model" (:name model)))
      (is (= "A test model" (:description model)))
      (is (= [0.5 0.5] (:baseline-distribution model)))
      (is (some? (:thresholds model)))
      (is (some? (:created-at model))))))

(deftest test-create-snapshot
  (testing "Create snapshot has required fields"
    (let [snap (models/create-snapshot "model-123" [0.3 0.7])]
      (is (some? (:id snap)))
      (is (= "model-123" (:model-id snap)))
      (is (= [0.3 0.7] (:distribution snap))))))

(deftest test-create-alert
  (testing "Create alert has required fields"
    (let [alert (models/create-alert "model-123" "high" 0.5 0.3 "Drift detected")]
      (is (some? (:id alert)))
      (is (= "model-123" (:model-id alert)))
      (is (= "high" (:level alert)))
      (is (= 0.5 (:psi alert))))))

;; ==== Client Tests ====

(deftest test-mock-claude-low-drift
  (testing "MockClaudeClient returns minimal severity for low PSI"
    (let [result (clients/analyze-drift "my-model" 0.05 0.02)]
      (is (= "minimal" (:severity result)))
      (is (string? (:analysis result)))
      (is (string? (:recommendation result))))))

(deftest test-mock-claude-moderate-drift
  (testing "MockClaudeClient returns moderate severity"
    (let [result (clients/analyze-drift "my-model" 0.15 0.1)]
      (is (= "moderate" (:severity result))))))

(deftest test-mock-claude-significant-drift
  (testing "MockClaudeClient returns significant severity"
    (let [result (clients/analyze-drift "my-model" 0.5 0.3)]
      (is (= "significant" (:severity result))))))

;; ==== Service Tests ====

(deftest test-register-and-get-model
  (testing "Register a model and retrieve it"
    (let [model (svc/register-model {:name "svc-model"
                                      :baseline-distribution sample-baseline})]
      (is (some? (:id model)))
      (is (= model (svc/get-model (:id model)))))))

(deftest test-list-models
  (testing "List all models"
    (svc/register-model {:name "m1" :baseline-distribution [0.5 0.5]})
    (svc/register-model {:name "m2" :baseline-distribution [0.3 0.7]})
    (is (= 2 (count (svc/list-models))))))

(deftest test-delete-model
  (testing "Delete a model"
    (let [model (svc/register-model {:name "del-me" :baseline-distribution [0.5 0.5]})]
      (is (true? (svc/delete-model (:id model))))
      (is (nil? (svc/get-model (:id model)))))))

(deftest test-delete-nonexistent
  (testing "Delete nonexistent model returns nil"
    (is (nil? (svc/delete-model "nonexistent-id")))))

(deftest test-add-and-list-snapshots
  (testing "Add snapshots and list them"
    (let [model (svc/register-model {:name "snap-model" :baseline-distribution sample-baseline})
          _ (svc/add-snapshot (:id model) similar-dist)
          _ (svc/add-snapshot (:id model) drifted-dist)
          snaps (svc/list-snapshots (:id model))]
      (is (= 2 (count snaps))))))

(deftest test-detect-drift-low
  (testing "Detect low drift with similar distribution"
    (let [model (svc/register-model {:name "drift-low" :baseline-distribution sample-baseline})
          _ (svc/add-snapshot (:id model) similar-dist)
          result (svc/detect-drift (:id model))]
      (is (= "low" (:drift-level result)))
      (is (nil? (:alert result))))))

(deftest test-detect-drift-high
  (testing "Detect high drift with very different distribution"
    (let [model (svc/register-model {:name "drift-high" :baseline-distribution sample-baseline})
          _ (svc/add-snapshot (:id model) drifted-dist)
          result (svc/detect-drift (:id model))]
      (is (= "high" (:drift-level result)))
      (is (some? (:alert result))))))

(deftest test-detect-drift-with-provided-distribution
  (testing "Detect drift with inline distribution"
    (let [model (svc/register-model {:name "drift-inline" :baseline-distribution sample-baseline})
          result (svc/detect-drift (:id model) :distribution drifted-dist)]
      (is (some? (:psi result)))
      (is (some? (:kl-divergence result))))))

(deftest test-global-stats
  (testing "Global stats returns correct counts"
    (let [m1 (svc/register-model {:name "s1" :baseline-distribution sample-baseline})
          m2 (svc/register-model {:name "s2" :baseline-distribution sample-baseline})]
      (svc/add-snapshot (:id m1) drifted-dist)
      (svc/detect-drift (:id m1))
      (let [st (svc/global-stats)]
        (is (= 2 (:total-models st)))
        (is (= 1 (:total-snapshots st)))
        (is (>= (:total-alerts st) 1))))))

;; ==== HTTP / Ring Tests ====

(deftest test-health-endpoint
  (testing "GET /health returns ok"
    (let [resp (get-json "/health")
          body (:body resp)]
      (is (= 200 (:status resp)))
      (is (= "ok" (get body "status"))))))

(deftest test-register-model-endpoint
  (testing "POST /api/models creates a model"
    (let [resp (post-json "/api/models"
                          {"name" "http-model"
                           "baseline_distribution" sample-baseline})
          body (:body resp)
          data (get body "data")]
      (is (= 201 (:status resp)))
      (is (some? (get data "id")))
      (is (= "http-model" (get data "name"))))))

(deftest test-register-model-missing-name
  (testing "POST /api/models without name returns 400"
    (let [resp (post-json "/api/models" {"baseline_distribution" [0.5 0.5]})]
      (is (= 400 (:status resp))))))

(deftest test-list-models-endpoint
  (testing "GET /api/models lists models"
    (post-json "/api/models" {"name" "lm1" "baseline_distribution" [0.5 0.5]})
    (let [resp (get-json "/api/models")
          body (:body resp)]
      (is (= 200 (:status resp)))
      (is (= 1 (get body "count"))))))

(deftest test-get-model-endpoint
  (testing "GET /api/models/:id returns model"
    (let [create-resp (post-json "/api/models" {"name" "gm1" "baseline_distribution" [0.5 0.5]})
          id (get-in (:body create-resp) ["data" "id"])
          resp (get-json (str "/api/models/" id))
          body (:body resp)]
      (is (= 200 (:status resp)))
      (is (= "gm1" (get-in body ["data" "name"]))))))

(deftest test-get-model-not-found
  (testing "GET /api/models/:id returns 404 for unknown model"
    (let [resp (get-json "/api/models/nonexistent")]
      (is (= 404 (:status resp))))))

(deftest test-delete-model-endpoint
  (testing "DELETE /api/models/:id deletes model"
    (let [create-resp (post-json "/api/models" {"name" "dm1" "baseline_distribution" [0.5 0.5]})
          id (get-in (:body create-resp) ["data" "id"])
          del-resp (delete-req (str "/api/models/" id))]
      (is (= 204 (:status del-resp))))))

(deftest test-snapshot-endpoints
  (testing "POST and GET snapshots"
    (let [create-resp (post-json "/api/models" {"name" "snp1" "baseline_distribution" sample-baseline})
          id (get-in (:body create-resp) ["data" "id"])
          snap-resp (post-json (str "/api/models/" id "/snapshots")
                               {"distribution" similar-dist})
          list-resp (get-json (str "/api/models/" id "/snapshots"))
          list-body (:body list-resp)]
      (is (= 201 (:status snap-resp)))
      (is (= 200 (:status list-resp)))
      (is (= 1 (get list-body "count"))))))

(deftest test-detect-endpoint
  (testing "POST /api/models/:id/detect runs drift detection"
    (let [create-resp (post-json "/api/models" {"name" "det1" "baseline_distribution" sample-baseline})
          id (get-in (:body create-resp) ["data" "id"])
          det-resp (post-json (str "/api/models/" id "/detect")
                              {"distribution" drifted-dist})
          body (:body det-resp)
          data (get body "data")]
      (is (= 200 (:status det-resp)))
      (is (some? (get data "psi")))
      (is (some? (get data "drift-level"))))))

(deftest test-alerts-endpoint
  (testing "GET /api/models/:id/alerts returns alerts after drift"
    (let [create-resp (post-json "/api/models" {"name" "alrt1" "baseline_distribution" sample-baseline})
          id (get-in (:body create-resp) ["data" "id"])
          _ (post-json (str "/api/models/" id "/detect")
                       {"distribution" drifted-dist})
          alerts-resp (get-json (str "/api/models/" id "/alerts"))
          body (:body alerts-resp)]
      (is (= 200 (:status alerts-resp)))
      (is (>= (get body "count") 1)))))

(deftest test-thresholds-endpoint
  (testing "PUT /api/models/:id/thresholds updates thresholds"
    (let [create-resp (post-json "/api/models" {"name" "thr1" "baseline_distribution" sample-baseline})
          id (get-in (:body create-resp) ["data" "id"])
          thr-resp (put-json (str "/api/models/" id "/thresholds")
                             {"psi_low" 0.05 "psi_medium" 0.2})
          body (:body thr-resp)
          data (get body "data")]
      (is (= 200 (:status thr-resp)))
      (is (some? data)))))

(deftest test-stats-endpoint
  (testing "GET /api/stats returns global statistics"
    (post-json "/api/models" {"name" "st1" "baseline_distribution" sample-baseline})
    (let [resp (get-json "/api/stats")
          body (:body resp)
          data (get body "data")]
      (is (= 200 (:status resp)))
      (is (= 1 (get data "total-models"))))))

(deftest test-not-found-route
  (testing "Unknown route returns 404"
    (let [resp (get-json "/api/nonexistent")]
      (is (= 404 (:status resp))))))
