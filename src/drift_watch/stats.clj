(ns drift-watch.stats
  "Statistical methods for drift detection: PSI and KL divergence.")

(def ^:private epsilon 1e-10)

(defn- safe-val
  "Clamp a value to avoid zero/negative in log calculations."
  [v]
  (max v epsilon))

(defn psi
  "Calculate Population Stability Index between expected and actual distributions.
   Both should be sequences of proportions that sum to 1.
   PSI = Sum of (actual_i - expected_i) * ln(actual_i / expected_i)"
  [expected actual]
  (when (and (seq expected) (seq actual) (= (count expected) (count actual)))
    (reduce + 0.0
            (map (fn [e a]
                   (let [e' (safe-val e)
                         a' (safe-val a)]
                     (* (- a' e') (Math/log (/ a' e')))))
                 expected actual))))

(defn kl-divergence
  "Calculate KL divergence from distribution p to distribution q.
   KL(p||q) = Sum of p_i * ln(p_i / q_i)"
  [p q]
  (when (and (seq p) (seq q) (= (count p) (count q)))
    (reduce + 0.0
            (map (fn [pi qi]
                   (let [pi' (safe-val pi)
                         qi' (safe-val qi)]
                     (* pi' (Math/log (/ pi' qi')))))
                 p q))))

(defn classify-drift
  "Classify drift severity based on PSI value.
   Returns alert level string."
  [psi-value]
  (cond
    (nil? psi-value)   "unknown"
    (< psi-value 0.1)  "low"
    (<= psi-value 0.25) "medium"
    :else               "high"))

(defn normalize-distribution
  "Normalize a sequence of numbers to sum to 1.0 (make it a probability distribution)."
  [dist]
  (when (seq dist)
    (let [total (reduce + 0.0 dist)]
      (if (> total 0)
        (mapv #(/ % total) dist)
        dist))))
