(ns build
  "Build and publish com.dcj/honeysql-postgis to Clojars.

  REPLACES depstar, which carried the version in an alias key where nothing
  could check it against a tag, and whose :deploy was aimed at acn-snapshots.
  This library had never been released: the artifact three repos resolved was
  com.dcj/honeysql-postgis 0.3.0-SNAPSHOT, and asp-clj had to declare the
  snapshot repository in its own :mvn/repos to resolve it at all, with comments
  recording that a clean runner failed with `Could not find artifact`.

  CLOJARS RATHER THAN acn-releases, because nothing here is about aircraft
  noise: it is PostGIS function helpers for HoneySQL."
  (:refer-clojure :exclude [test])
  (:require [build-provenance.write :as bp]
            [clojure.string :as str]
            [clojure.tools.build.api :as b]
            [codox.md.build :as doc]
            [deps-deploy.deps-deploy :as dd]))

(def lib 'com.dcj/honeysql-postgis)

;; THE ONE PLACE. The jar, the pom, the scm tag and the install coordinate all
;; read it from here. It used to be :mvn/version in an alias, which depstar read
;; through :exec-args and no guard could compare against a tag.
(def version "0.3.0")

(def ^:private class-dir "target/classes")
(def ^:private github "dcj/honeysql-postgis")
(def ^:private description
  "PostGIS function helpers for HoneySQL")

(defn- git
  [& args]
  (let [{:keys [exit out err]} (b/process {:command-args (into ["git"] args)
                                           :out :capture :err :capture})]
    (when-not (zero? exit)
      (throw (ex-info (str "git " (str/join " " args) " failed: "
                           (str/trim (or err out "")))
                      {:args (vec args) :exit exit})))
    (str/trim (or out ""))))

(defn test "Run all the tests." [opts]
  (let [basis (b/create-basis {:aliases [:test]})
        {:keys [exit]} (b/process (b/java-command {:basis     basis
                                                   :main      'clojure.main
                                                   :main-args ["-m" "kaocha.runner"
                                                               "--config-file" "tests.edn"]}))]
    (when-not (zero? exit) (throw (ex-info "tests failed" {:exit exit}))))
  opts)

(defn- jar-opts
  [opts]
  (assoc opts
         :lib lib :version version
         :jar-file (format "target/%s-%s.jar" (name lib) version)
         :description description
         :url (str "https://github.com/" github)
         ;; :pom-data rather than :licenses, so the license reaches the POM,
         ;; which is what Clojars displays.
         :pom-data [[:licenses
                     [:license
                      [:name "MIT"]
                      [:url "https://opensource.org/licenses/MIT"]]]]
         :scm {:tag (str "v" version)
               :url (str "https://github.com/" github)}
         :basis (b/create-basis {})
         :class-dir class-dir
         :target "target"
         :src-dirs ["src"]))

(defn ci "Test, generate docs, write provenance, build the jar." [opts]
  (test opts)
  (b/delete {:path "target"})
  (let [opts (jar-opts opts)]
    (println "\nWriting pom.xml...")
    (b/write-pom opts)
    (println "\nGenerating API docs...")
    (doc/generate-docs {:lib lib :version version
                        :description description
                        :source-uri (str "https://github.com/" github
                                         "/blob/{git-commit}/{filepath}#L{line}")})
    (println "\nCopying source...")
    (b/copy-dir {:src-dirs ["resources" "src" "target/doc-resources"]
                 :target-dir class-dir})
    (println "\nWriting build provenance...")
    (bp/write! {:lib lib :version version :class-dir class-dir})
    (println "\nBuilding JAR...")
    (b/jar opts)
    (println (str "\n" (:jar-file opts) " built."))
    opts))

(defn install "Install the jar into ~/.m2." [opts]
  (b/install (jar-opts opts))
  opts)

(defn tag "Tag HEAD as v<version>." [opts]
  (when (str/ends-with? version "-SNAPSHOT")
    (throw (ex-info (str "refusing to tag a snapshot: " version) {:version version})))
  (let [t    (str "v" version)
        head (git "rev-parse" "HEAD")]
    (if (str/blank? (git "tag" "-l" t))
      (do (git "tag" "-a" t "-m" (str (name lib) " " version))
          (println "tagged" t "at" (subs head 0 8)))
      ;; Idempotent where it already points here, and refusing where it does
      ;; not: moving a published tag is how two artifacts come to claim a
      ;; version.
      (if (= head (git "rev-list" "-n" "1" t))
        (println t "already points at" (subs head 0 8))
        (throw (ex-info (str t " exists and points elsewhere") {:tag t :head head}))))
    opts))

(def ^:private clojars-token-var
  "The deploy token for a group, since the tokens are scoped per group and
  slipset/deps-deploy reads only CLOJARS_PASSWORD.

  `~/.zshrc` holds one per group under a distinctive name rather than setting
  CLOJARS_PASSWORD, because more than one exists. Selecting by group here is
  what lets `clojure -T:build deploy` work with nothing passed in."
  {"com.dcj"                 "CLOJARS_TOKEN_COM_DCJ"
   "energy.grid-coordination" "CLOJARS_TOKEN_ENERGY_GRID"})

(defn- credentials
  []
  (let [group (namespace lib)
        var   (get clojars-token-var group)
        token (or (some-> var System/getenv)
                  (System/getenv "CLOJARS_PASSWORD"))
        user  (System/getenv "CLOJARS_USERNAME")]
    (when (str/blank? token)
      (throw (ex-info (str "no Clojars token for group " group
                           ". Expected " (or var "CLOJARS_PASSWORD")
                           " in the environment; source ~/.zshrc.")
                      {:group group :expected var})))
    (when (str/blank? user)
      (throw (ex-info "CLOJARS_USERNAME is not set" {})))
    {:username user :password token}))

(defn- check-deployable!
  "Refuse unless the artifact corresponds to this commit, tagged."
  []
  (let [dirty (->> (str/split-lines (git "status" "--porcelain"))
                   (remove str/blank?)
                   (remove #(str/starts-with? % "??")))]
    (when (seq dirty)
      (throw (ex-info (str "refusing to deploy: uncommitted changes to tracked files, so the "
                           "artifact would not correspond to any commit: " (pr-str (vec dirty)))
                      {:dirty (vec dirty)}))))
  (let [t (str "v" version)]
    (when (str/blank? (git "tag" "-l" t))
      (throw (ex-info (str "refusing to deploy: no tag " t ". Run `clojure -T:build tag` first.")
                      {:tag t})))
    (when-not (= (git "rev-parse" "HEAD") (git "rev-list" "-n" "1" t))
      (throw (ex-info (str "refusing to deploy: " t " does not point at HEAD") {:tag t})))))

(defn deploy "Build, check, and publish to Clojars." [opts]
  (let [{:keys [jar-file] :as opts} (ci opts)]
    (check-deployable!)
    (dd/deploy {:installer :remote
                :artifact  (b/resolve-path jar-file)
                :pom-file  (b/pom-path (select-keys opts [:lib :class-dir]))
                :repository {"clojars" (assoc (credentials)
                                              :url "https://repo.clojars.org/")}})
    (println "\ndeployed" lib version "to Clojars")
    opts))
