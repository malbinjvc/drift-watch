(defproject drift-watch "0.1.0"
  :description "AI Model Drift Detection Service"
  :url "https://github.com/malbinjose/drift-watch"
  :license {:name "MIT"}
  :dependencies [[org.clojure/clojure "1.11.1"]
                 [ring/ring-core "1.10.0"]
                 [ring/ring-jetty-adapter "1.10.0"]
                 [ring/ring-json "0.5.1"]
                 [compojure "1.7.1"]
                 [org.clojure/data.json "2.4.0"]]
  :main drift-watch.core
  :aot [drift-watch.core]
  :target-path "target/%s"
  :profiles {:dev {:dependencies [[ring/ring-mock "0.4.0"]]}
             :uberjar {:aot :all
                        :jvm-opts ["-Dclojure.compiler.direct-linking=true"]}})
