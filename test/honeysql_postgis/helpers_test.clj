(ns honeysql-postgis.helpers-test
  "What each helper renders to, asserted as SQL rather than as a vector.

  THE RENDERED SQL IS THE POINT. Every function here returns a HoneySQL vector,
  and HoneySQL renders a hand-written vector identically, so a test comparing
  vectors would only restate the implementation. What is worth pinning is the
  SQL a consumer gets, and in two cases what the helper adds to the bare call.

  `honey.sql/format-expr` returns [sql & params], so both the shape and the
  bound values are asserted: the SRID stays a parameter and acquires a cast,
  rather than being inlined.

  There were no tests before, and this library had never been released: the
  artifact three repos resolved was a 0.3.0-SNAPSHOT."
  (:require [clojure.test :refer [deftest is testing]]
            [honey.sql :as sql]
            [honeysql-postgis.helpers :as h]))

;;; ---------------------------------------------------------------------------
;;; The two that add something

(deftest transform-and-set-srid-cast-the-srid-to-integer
  (testing "ST_Transform casts its SRID, and keeps it a parameter"
    ;; THE REASON THIS LIBRARY IS NOT MERELY SUGAR. A bound parameter reaches
    ;; PostGIS as bigint while the function signature takes integer, so the
    ;; call does not resolve: `function st_transform(geometry, bigint) does not
    ;; exist`. The cast is the fix, and encoding it is why these two earn a
    ;; named function where the other ten do not.
    (is (= ["ST_TRANSFORM(g, CAST(? AS INTEGER))" 6419]
           (sql/format-expr (h/ST_Transform :g 6419)))))

  (testing "ST_SetSRID likewise"
    (is (= ["ST_SETSRID(g, CAST(? AS INTEGER))" 4326]
           (sql/format-expr (h/ST_SetSRID :g 4326)))))

  (testing "and the bare call, which these exist to avoid, has no cast"
    (is (= ["ST_TRANSFORM(g, ?)" 6419]
           (sql/format-expr [:ST_Transform :g 6419]))
        "PostGIS then sees bigint for the parameter and the call fails")))

;;; ---------------------------------------------------------------------------
;;; The pass-throughs

(deftest the-pass-throughs-render-their-function
  (testing "one argument"
    (is (= ["ST_X(g)"]          (sql/format-expr (h/ST_X :g))))
    (is (= ["ST_Y(g)"]          (sql/format-expr (h/ST_Y :g))))
    (is (= ["ST_Z(g)"]          (sql/format-expr (h/ST_Z :g))))
    (is (= ["ST_M(g)"]          (sql/format-expr (h/ST_M :g))))
    (is (= ["ST_ASTEXT(g)"]     (sql/format-expr (h/ST_AsText :g))))
    (is (= ["ST_DUMPPOINTS(g)"] (sql/format-expr (h/ST_DumpPoints :g)))))

  (testing "two arguments"
    (is (= ["ST_3DDISTANCE(a, b)"]     (sql/format-expr (h/ST_3DDistance :a :b))))
    (is (= ["ST_3DCLOSESTPOINT(a, b)"] (sql/format-expr (h/ST_3DClosestPoint :a :b))))
    (is (= ["ST_MAKELINE(a, b)"]       (sql/format-expr (h/ST_MakeLine :a :b)))))

  (testing "three arguments, each a parameter"
    (is (= ["ST_MAKEPOINT(?, ?, ?)" 1 2 3] (sql/format-expr (h/ST_MakePoint 1 2 3))))))

(deftest the-pass-throughs-equal-the-bare-vector
  (testing "each returns exactly the vector it would be replaced by"
    ;; Stated as a test because it is the argument AGAINST keeping these ten:
    ;; they add a symbol name and nothing else. The two above are different, and
    ;; this test is what shows the difference is real rather than asserted.
    (doseq [[helper bare] [[(h/ST_X :g)                 [:ST_X :g]]
                           [(h/ST_Y :g)                 [:ST_Y :g]]
                           [(h/ST_Z :g)                 [:ST_Z :g]]
                           [(h/ST_M :g)                 [:ST_M :g]]
                           [(h/ST_AsText :g)            [:ST_AsText :g]]
                           [(h/ST_DumpPoints :g)        [:ST_DumpPoints :g]]
                           [(h/ST_3DDistance :a :b)     [:ST_3DDistance :a :b]]
                           [(h/ST_3DClosestPoint :a :b) [:ST_3DClosestPoint :a :b]]
                           [(h/ST_MakeLine :a :b)       [:ST_MakeLine :a :b]]
                           [(h/ST_MakePoint 1 2 3)      [:ST_MakePoint 1 2 3]]]]
      (is (= bare helper))))

  (testing "while the two cast-injecting ones do NOT"
    (is (not= [:ST_Transform :g 6419] (h/ST_Transform :g 6419)))
    (is (not= [:ST_SetSRID :g 4326]   (h/ST_SetSRID :g 4326)))))

;;; ---------------------------------------------------------------------------
;;; Composition, which is how they are actually used

(deftest helpers-compose
  (testing "the shape every caller writes: make a point, set its SRID, project it"
    (is (= [(str "ST_TRANSFORM(ST_SETSRID(ST_MAKEPOINT(?, ?, ?), "
                 "CAST(? AS INTEGER)), CAST(? AS INTEGER))")
            -122.0 37.5 16.1 4326 6419]
           (sql/format-expr (-> (h/ST_MakePoint -122.0 37.5 16.1)
                                (h/ST_SetSRID 4326)
                                (h/ST_Transform 6419))))
        "both casts survive composition, and the parameters stay in order"))

  (testing "a distance between a column and a projected point"
    (is (= ["ST_3DDISTANCE(t_trajectory, ST_TRANSFORM(ST_MAKEPOINT(?, ?, ?), CAST(? AS INTEGER)))"
            1 2 3 6419]
           (sql/format-expr
            (h/ST_3DDistance :t_trajectory
                             (h/ST_Transform (h/ST_MakePoint 1 2 3) 6419)))))))
