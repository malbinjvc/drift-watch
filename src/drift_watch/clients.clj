(ns drift-watch.clients
  "MockClaudeClient for AI-powered drift analysis.")

(defn analyze-drift
  "MockClaudeClient: returns deterministic drift analysis text based on PSI value.
   In production this would call the Claude API."
  [model-name psi-value kl-value]
  (let [severity (cond
                   (< psi-value 0.1)  "minimal"
                   (<= psi-value 0.25) "moderate"
                   :else               "significant")]
    {:analysis (str "Drift analysis for model '" model-name "': "
                    "The model shows " severity " drift with a PSI of "
                    (format "%.4f" (double psi-value))
                    " and KL divergence of "
                    (format "%.4f" (double kl-value)) ". ")
     :recommendation (cond
                       (< psi-value 0.1)
                       "No action required. Distribution remains stable."
                       (<= psi-value 0.25)
                       "Monitor closely. Consider retraining if drift persists."
                       :else
                       "Immediate retraining recommended. Significant distribution shift detected.")
     :severity severity
     :confidence 0.95}))
