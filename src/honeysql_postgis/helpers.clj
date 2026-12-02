(ns honeysql-postgis.helpers
  "PostGIS functions as HoneySQL expressions.

  Each returns a vector in HoneySQL's DSL, so they compose with each other and
  with anything else HoneySQL accepts, and nothing here calls HoneySQL: it is
  not a dependency.

  TWO OF THEM DO MORE THAN NAME A FUNCTION. `ST_Transform` and `ST_SetSRID`
  cast their SRID to integer, because a bound parameter reaches PostGIS as
  bigint while both signatures take integer, and the call then does not
  resolve. The other ten return exactly the vector you would write by hand, so
  they are a naming convenience: (ST_X :g) reads as PostGIS where [:ST_X :g]
  reads as data.")


(defn ST_MakePoint
  "A 3D point from `x`, `y` and `z`, which carry no SRID until one is set."
  [x y z]
  [:ST_MakePoint x y z])


(defn ST_Transform
  "`g` projected into `srid`.

  THE SRID IS CAST TO INTEGER. As a bound parameter it reaches PostGIS as
  bigint, and the signature takes integer, so the call does not resolve:
  `function st_transform(geometry, bigint) does not exist`. The value stays a
  parameter; only its type is pinned."
  [g srid]
  [:ST_Transform g [:cast srid :integer]])


(defn ST_SetSRID
  "`g` labelled as being in `srid`, without reprojecting it.

  THE SRID IS CAST TO INTEGER, for the reason given on `ST_Transform`. Setting
  an SRID declares what the coordinates already mean; `ST_Transform` converts
  them."
  [g srid]
  [:ST_SetSRID g [:cast srid :integer]])


(defn ST_3DDistance
  "The shortest 3D distance between `g1` and `g2`, in the units of their SRID."
  [g1 g2]
  [:ST_3DDistance g1 g2])


(defn ST_AsText
  "`g` as WKT."
  [g]
  [:ST_AsText g])


(defn ST_3DClosestPoint
  "The point on `g1` closest to `g2` in three dimensions."
  [g1 g2]
  [:ST_3DClosestPoint g1 g2])


(defn ST_X
  "The X ordinate of `g`, which is longitude in a geographic SRID."
  [g]
  [:ST_X g])


(defn ST_Y
  "The Y ordinate of `g`, which is latitude in a geographic SRID."
  [g]
  [:ST_Y g])


(defn ST_Z
  "The Z ordinate of `g`."
  [g]
  [:ST_Z g])


(defn ST_M
  "The M ordinate of `g`, the fourth dimension of an XYZM geometry."
  [g]
  [:ST_M g])


(defn ST_DumpPoints
  "The vertices of `g`, one row each, as a set of geometry_dump rows."
  [g]
  [:ST_DumpPoints g])


(defn ST_MakeLine
  "A line from `g1` to `g2`."
  [g1 g2]
  [:ST_MakeLine g1 g2])


;; https://en.wikipedia.org/wiki/Join_(SQL)#Cross_join

;; (defmethod honeysql.format/format-clause :cross-join [[_ join-groups] _]
;;   (honeysql.format/space-join (map #(apply honeysql.format/format-join :cross %)
;;                                    (partition 2 join-groups))))

;; (defhelper cross-join [m args]
;;   (assoc m :cross-join (first args)))

;; (honeysql.format/register-clause! :cross-join 152) ;; TODO: Danger Will Robinson!

;; HoneySQL array syntax: https://github.com/jkk/honeysql/issues/85

;; The new WITH helper doesn't work with multiple ctes  https://github.com/jkk/honeysql/issues/164

;; Added OVER (PARTITION BY) clause #61
;; https://github.com/jkk/honeysql/pull/61/commits/9cf71871f3768bfd7f7b9912cc13a3e5c275a626
