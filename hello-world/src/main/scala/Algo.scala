import java.nio.charset.StandardCharsets
import java.nio.file.{Files, Path, Paths}
import scala.annotation.tailrec
import scala.collection.immutable.BitSet
import scala.collection.mutable
import scala.jdk.CollectionConverters._

// scala version 2.12.12

final class SymPackedAdjacencyLayer5(val n: Int) {
	private val pairs: Long = n.toLong * (n.toLong - 1L) / 2L
	private val words: Int = ((pairs + 63L) >>> 6).toInt
	private val data: Array[Long] = new Array[Long](words)

	def rawPairs: Long = pairs
	def rawData: Array[Long] = data

	def rowOffset(i: Int): Long =
		i.toLong * (n.toLong - 1L) - (i.toLong * (i.toLong - 1L)) / 2L

	def getEdge(i: Int, j: Int): Long =
		rowOffset(i) + (j - i - 1)

	def setAt(k: Long): Unit = {
		val w: Int = (k >>> 6).toInt
		val b: Int = (k & 63L).toInt
		data(w) = data(w) | (1L << b)
	}
}

final class EdgeCounts5(val m: Long, val chunkSize: Int) {
	private val chunks: Array[Array[Byte]] = {
		val numChunks: Int = ((m + chunkSize.toLong - 1L) / chunkSize.toLong).toInt
		Array.tabulate(numChunks) { ci =>
			val start: Long = ci.toLong * chunkSize.toLong
			val len: Int = {
				val rem: Long = m - start
				if (rem >= chunkSize.toLong) chunkSize else rem.toInt
			}
			new Array[Byte](len)
		}
	}

	private def chunkIndex(k: Long): Int =
		(k / chunkSize.toLong).toInt

	private def chunkOffset(k: Long): Int = {
		(k % chunkSize.toLong).toInt
	}

	def inc(k: Long): Unit = {
		val ci: Int = chunkIndex(k)
		val off: Int = chunkOffset(k)
		val v: Int = chunks(ci)(off) & 255
		chunks(ci)(off) = (v + 1).toByte
	}

	def get(k: Long): Int = {
		val ci: Int = chunkIndex(k)
		val off: Int = chunkOffset(k)
		chunks(ci)(off) & 255
	}

	def setZero(k: Long): Unit = {
		if (k < 0L || k >= m) ()
		else {
			val ci: Int = chunkIndex(k)
			val off: Int = chunkOffset(k)
			chunks(ci)(off) = 0.toByte
		}
	}

	def zeroRange(k0in: Long, k1in: Long): Unit = {
		val k0: Long = math.max(0L, k0in)
		val k1: Long = math.min(m, k1in)
		if (k1 <= k0) ()
		else {
			val ci0: Int = chunkIndex(k0)
			val ci1: Int = chunkIndex(k1 - 1L)

			if (ci0 == ci1) {
				val o0: Int = chunkOffset(k0)
				val o1: Int = chunkOffset(k1 - 1L) + 1
				java.util.Arrays.fill(chunks(ci0), o0, o1, 0.toByte)
			} else {
				val o0: Int = chunkOffset(k0)
				java.util.Arrays.fill(chunks(ci0), o0, chunks(ci0).length, 0.toByte)

				(ci0 + 1 until ci1).foreach(ci => java.util.Arrays.fill(chunks(ci), 0.toByte))

				val o1: Int = chunkOffset(k1 - 1L) + 1
				java.util.Arrays.fill(chunks(ci1), 0, o1, 0.toByte)
			}
		}
	}
}

object GraphAlgorithms5 {

	private final class DSU5(val n: Int) {
		private val parent: Array[Int] = Array.tabulate(n)(i => i)
		private val rank: Array[Int] = new Array[Int](n)

		def find(x0: Int): Int = {
			@tailrec
			def root(x: Int): Int =
				if (parent(x) == x) x else root(parent(x))

			val r: Int = root(x0)

			@tailrec
			def compress(x: Int): Unit =
				if (parent(x) == x) ()
				else {
					val p: Int = parent(x)
					parent(x) = r
					compress(p)
				}

			compress(x0)
			r
		}

		def union(a: Int, b: Int): Unit = {
			val ra: Int = find(a)
			val rb: Int = find(b)
			if (ra == rb) ()
			else if (rank(ra) < rank(rb)) parent(ra) = rb
			else if (rank(ra) > rank(rb)) parent(rb) = ra
			else {
				parent(rb) = ra
				rank(ra) += 1
			}
		}
	}

	private final case class CSR5(offset: Array[Int], nbrs: Array[Int])

	private def buildCSR5(n: Int, u: Vector[Int], v: Vector[Int], deg: Array[Int]): CSR5 = {
		val offset: Array[Int] = deg.scanLeft(0)(_ + _)
		val nbrs: Array[Int] = new Array[Int](offset(n))
		val writePos: Array[Int] = offset.clone()

		u.indices.foreach { e =>
			val a: Int = u(e)
			val b: Int = v(e)

			val pa: Int = writePos(a)
			nbrs(pa) = b
			writePos(a) = pa + 1

			val pb: Int = writePos(b)
			nbrs(pb) = a
			writePos(b) = pb + 1
		}

		CSR5(offset, nbrs)
	}

	private def sortCSRNeighbors5(n: Int, csr: CSR5): Unit =
		(0 until n).foreach { v =>
			val a: Int = csr.offset(v)
			val b: Int = csr.offset(v + 1)
			if (b - a > 1) java.util.Arrays.sort(csr.nbrs, a, b)
		}

	private def buildThresholdedEdges5(
		n: Int,
		counts: EdgeCounts5,
		kThreshold: Int
	): (Vector[Int], Vector[Int], Array[Int]) = {
		val deg: Array[Int] = new Array[Int](n)

		val (u, v, _k) =
			(0 until n).foldLeft((Vector.empty[Int], Vector.empty[Int], 0L)) { case ((uAcc, vAcc, k0), i) =>
				(i + 1 until n).foldLeft((uAcc, vAcc, k0)) { case ((u2, v2, k), j) =>
					if (counts.get(k) >= kThreshold) {
						deg(i) += 1
						deg(j) += 1
						(u2 :+ i, v2 :+ j, k + 1L)
					} else {
						(u2, v2, k + 1L)
					}
				}
			}

		(u, v, deg)
	}

	private def tCoreAlive5(n: Int, csr: CSR5, deg0: Array[Int], t: Int): Array[Boolean] = {
		val alive: Array[Boolean] = Array.fill(n)(true)
		val deg: Array[Int] = deg0.clone()

		@tailrec
		def peel(q: mutable.ArrayDeque[Int]): Unit = {
			if (q.isEmpty) ()
			else {
				val v: Int = q.removeHead()
				if (!alive(v)) peel(q)
				else if (deg(v) >= t) peel(q)
				else {
					alive(v) = false
					val start: Int = csr.offset(v)
					val end: Int = csr.offset(v + 1)
					(start until end).foreach { p =>
						val u: Int = csr.nbrs(p)
						if (alive(u)) {
							deg(u) -= 1
							if (deg(u) < t) q.append(u)
						}
					}
					peel(q)
				}
			}
		}

		val q0: mutable.ArrayDeque[Int] =
			mutable.ArrayDeque.from((0 until n).filter(i => deg(i) < t))

		peel(q0)
		alive
	}

	private def filterEdgesByAlive5(
		n: Int,
		u: Vector[Int],
		v: Vector[Int],
		alive: Array[Boolean]
	): (Vector[Int], Vector[Int], Array[Int]) = {
		val deg: Array[Int] = new Array[Int](n)

		val (uu, vv) =
			u.indices.foldLeft((Vector.empty[Int], Vector.empty[Int])) { case ((uuAcc, vvAcc), e) =>
				val a: Int = u(e)
				val b: Int = v(e)
				if (alive(a) && alive(b)) {
					deg(a) += 1
					deg(b) += 1
					(uuAcc :+ a, vvAcc :+ b)
				} else {
					(uuAcc, vvAcc)
				}
			}

		(uu, vv, deg)
	}

	@tailrec
	private def intersectCount5(
		nbrs: Array[Int],
		a0: Int,
		a1: Int,
		b0: Int,
		b1: Int,
		acc: Int
	): Int = {
		if (a0 >= a1 || b0 >= b1) acc
		else {
			val x: Int = nbrs(a0)
			val y: Int = nbrs(b0)
			if (x == y) intersectCount5(nbrs, a0 + 1, a1, b0 + 1, b1, acc + 1)
			else if (x < y) intersectCount5(nbrs, a0 + 1, a1, b0, b1, acc)
			else intersectCount5(nbrs, a0, a1, b0 + 1, b1, acc)
		}
	}

	private def sPruneEdges5(
		n: Int,
		u: Vector[Int],
		v: Vector[Int],
		csr: CSR5,
		sMin: Int
	): (Vector[Int], Vector[Int], Array[Int]) = {
		val deg: Array[Int] = new Array[Int](n)

		val (uu, vv) =
			u.indices.foldLeft((Vector.empty[Int], Vector.empty[Int])) { case ((uuAcc, vvAcc), e) =>
				val a: Int = u(e)
				val b: Int = v(e)

				val a0: Int = csr.offset(a)
				val a1: Int = csr.offset(a + 1)
				val b0: Int = csr.offset(b)
				val b1: Int = csr.offset(b + 1)

				val s: Int = intersectCount5(csr.nbrs, a0, a1, b0, b1, 0)
				if (s >= sMin) {
					deg(a) += 1
					deg(b) += 1
					(uuAcc :+ a, vvAcc :+ b)
				} else {
					(uuAcc, vvAcc)
				}
			}

		(uu, vv, deg)
	}

	def componentsAfterThresholdTPruneSPrune(
		n: Int,
		counts: EdgeCounts5,
		kThreshold: Int,
		t: Int,
		sMin: Int
	): List[BitSet] = {
		val (u0, v0, deg0) = buildThresholdedEdges5(n, counts, kThreshold)

		val csr0: CSR5 = buildCSR5(n, u0, v0, deg0)
		val alive0: Array[Boolean] = tCoreAlive5(n, csr0, deg0, t)

		val (u1, v1, deg1) = filterEdgesByAlive5(n, u0, v0, alive0)

		val csr1: CSR5 = buildCSR5(n, u1, v1, deg1)
		sortCSRNeighbors5(n, csr1)

		val (u2, v2, deg2) =
			if (sMin == 0) (u1, v1, deg1) else sPruneEdges5(n, u1, v1, csr1, sMin)

		val csr2: CSR5 = buildCSR5(n, u2, v2, deg2)
		val alive2: Array[Boolean] = tCoreAlive5(n, csr2, deg2, t)

		val dsu: DSU5 = new DSU5(n)
		u2.indices.foreach { e =>
			val a: Int = u2(e)
			val b: Int = v2(e)
			if (alive2(a) && alive2(b)) dsu.union(a, b)
		}

		val comps: mutable.HashMap[Int, mutable.BitSet] = new mutable.HashMap[Int, mutable.BitSet]()
		(0 until n).foreach { i =>
			if (alive2(i)) {
				val r: Int = dsu.find(i)
				val bs: mutable.BitSet = comps.getOrElseUpdate(r, mutable.BitSet.empty)
				bs.add(i)
			}
		}

		comps.valuesIterator
			.filter(_.nonEmpty)
			.map(bs => BitSet.fromBitMask(bs.toBitMask))
			.toList
	}
}

object Algo {

	private def projectRoot(): Path = {
		val cwd: Path = Paths.get(System.getProperty("user.dir")).toAbsolutePath
		if (cwd.getFileName.toString == "hello-world") cwd.getParent else cwd
	}

	private def parseFolderName(folderName: String): (Int, Int, Double, Double) = {
		val parts: Array[String] = folderName.split(":")
		val seed: Int = parts(0).toInt
		val n: Int = parts(1).toInt
		val pTrue: Double = parts(2).toDouble
		val pFalse: Double = parts(3).toDouble
		(seed, n, pTrue, pFalse)
	}

	private def layerIndexFromFilename(fn: String): Int =
		fn.split(":")(4).toInt

	private def loadTrueCliques(folder: Path): Vector[Vector[Int]] = {
		val path: Path = folder.resolve("true_cliques.csv")
		val lines: Vector[String] = Files.readAllLines(path, StandardCharsets.UTF_8).asScala.toVector.drop(1)

		val byId: Map[Int, Vector[Int]] =
			lines.foldLeft(Map.empty[Int, Vector[Int]]) { (acc, line) =>
				val s: String = line.trim
				if (s == "") acc
				else {
					val parts: Array[String] = s.split(",", 2)
					val cid: Int = parts(0).toInt
					val node: Int = parts(1).toInt
					acc.updated(cid, acc.getOrElse(cid, Vector.empty) :+ node)
				}
			}

		byId.toVector.sortBy(_._1).map(_._2)
	}

	private def loadLayers(folder: Path, n: Int, layers: Int): Vector[SymPackedAdjacencyLayer5] = {
		val empty: Vector[SymPackedAdjacencyLayer5] = Vector.tabulate(layers)(_ => new SymPackedAdjacencyLayer5(n))

		val files: Vector[String] =
			Files
				.list(folder)
				.iterator()
				.asScala
				.map(_.getFileName.toString)
				.filter(fn => fn != "true_cliques.csv")
				.toVector
				.sortBy(layerIndexFromFilename)

		require(files.length == layers, "expected exactly 10 layer files in each multiplex folder")

		files.foldLeft(empty) { (layersAcc, fn) =>
			val layerIdx: Int = layerIndexFromFilename(fn)
			val L: SymPackedAdjacencyLayer5 = layersAcc(layerIdx)
			val path: Path = folder.resolve(fn)

			val lines: Vector[String] = Files.readAllLines(path, StandardCharsets.UTF_8).asScala.toVector.drop(1)

			lines.foreach { line0 =>
				val line: String = line0.trim
				if (line != "") {
					val parts: Array[String] = line.split(",", 2)
					var i: Int = parts(0).toInt
					var j: Int = parts(1).toInt
					if (i > j) {
						val tmp: Int = i
						i = j
						j = tmp
					}
					val k: Long = L.getEdge(i, j)
					L.setAt(k)
				}
			}

			layersAcc
		}
	}

	@tailrec
	private def incSetBits5(word0: Long, base: Long, m: Long, counts: EdgeCounts5): Unit = {
		if (word0 == 0L) ()
		else {
			val b: Int = java.lang.Long.numberOfTrailingZeros(word0)
			val k: Long = base + b.toLong
			if (k < m) counts.inc(k)
			incSetBits5(word0 & (word0 - 1L), base, m, counts)
		}
	}

	private def flattenLayers(multiplex: Vector[SymPackedAdjacencyLayer5], chunkSize: Int): EdgeCounts5 = {
		val m: Long = multiplex.head.rawPairs
		val counts: EdgeCounts5 = new EdgeCounts5(m, chunkSize)

		multiplex.foreach { layer =>
			layer.rawData.zipWithIndex.foreach { case (word, wi) =>
				incSetBits5(word, wi.toLong * 64L, m, counts)
			}
		}

		counts
	}

	private def rowOffsetGlobal(n: Int, i: Int): Long =
		i.toLong * (n.toLong - 1L) - (i.toLong * (i.toLong - 1L)) / 2L

	private def clearIncidentEdgesInPlace(counts: EdgeCounts5, n: Int, nodes: BitSet): Unit = {
		nodes.foreach { v =>
			val k0: Long = rowOffsetGlobal(n, v)
			val k1: Long = k0 + (n.toLong - v.toLong - 1L)
			counts.zeroRange(k0, k1)

			(0 until v).foreach { j =>
				val k: Long = rowOffsetGlobal(n, j) + (v - j - 1).toLong
				counts.setZero(k)
			}
		}
	}

	private def isExactCliqueSet(found: BitSet, truth: Vector[Int]): Boolean =
		(found.size == truth.size) && truth.forall(found.contains)

	private def dedupCliques(cliques: List[BitSet]): List[BitSet] = {
		val (_, out) =
			cliques.foldLeft((Set.empty[BitSet], List.empty[BitSet])) { case ((seen, acc), c) =>
				if (seen.contains(c)) (seen, acc) else (seen + c, acc :+ c)
			}
		out
	}

	private def analyzeDetectionVsTruth(folderName: String, detected: List[BitSet], trueCliques: Vector[Vector[Int]]): Unit = {
		/*
		Compute experiment metrics, append one CSV row to ./experiment_results/scala_results,
		and print the schema header (column names) after writing.

		Definitions:
		- True cliques are disjoint sets T_0,...,T_{r-1}.
		- U_true := union of all true vertices.
		- Detected cliques are BitSets D_0,...,D_{q-1}.
		- For detected clique D:
			* trueIds(D) := { i : D intersects T_i }
			* hasImposters(D) iff D contains a vertex not in U_true
			* fake clique: trueIds(D) is empty
			* merged clique: trueIds(D).size >= 2 (may also have imposters)
			* poisoned clique: trueIds(D).size == 1 and hasImposters(D)
			* pure subset clique: trueIds(D).size == 1 and !hasImposters(D) (=> D ⊆ that T_i)

		Metrics (output order) match the Python implementation and the requested schema.
		*/

		val trueSets: Vector[Set[Int]] = trueCliques.map(_.toSet)
		val totalCountTrueCliques: Int = trueSets.length
		val totalCountDetectedCliques: Int = detected.length

		val trueUnion: Set[Int] = trueSets.foldLeft(Set.empty[Int])(_ ++ _)
		val detectedUnion: Set[Int] = detected.foldLeft(Set.empty[Int])((acc, d) => acc ++ d)

		val actorToTrue: Map[Int, Int] =
			trueSets.zipWithIndex.foldLeft(Map.empty[Int, Int]) { case (acc, (t, idx)) =>
				acc ++ t.iterator.map(x => x -> idx).toMap
			}

		val exactRecovered: Int =
			trueSets.count(t => detected.exists(d => d.toSet == t))

		def trueIdsAndImposters(d: BitSet): (Set[Int], Boolean) = {
			var ids: Set[Int] = Set.empty[Int]
			var imposters: Boolean = false
			d.iterator.foreach { v =>
				actorToTrue.get(v) match {
					case Some(cid) => ids = ids + cid
					case None => imposters = true
				}
			}
			(ids, imposters)
		}

		var fakeCliqueCount: Int = 0
		var mergedCliqueCount: Int = 0
		var poisenedCliqueCount: Int = 0

		var recoveredClean: Set[Int] = Set.empty[Int]

		detected.foreach { d =>
			if (d.nonEmpty) {
				val (ids, imposters) = trueIdsAndImposters(d)

				if (ids.isEmpty) {
					fakeCliqueCount += 1
				} else if (ids.size >= 2) {
					mergedCliqueCount += 1
				} else if (imposters) {
					poisenedCliqueCount += 1
				} else {
					recoveredClean = recoveredClean ++ d.iterator.toSet
				}
			}
		}

		val trueCliquesWithNonemptySubsetDetectedCount: Int =
			trueSets.zipWithIndex.count { case (t, cid) =>
				detected.exists { d =>
					if (d.isEmpty) false
					else {
						val (ids, imposters) = trueIdsAndImposters(d)
						(!imposters) && (ids.size == 1) && (ids.head == cid)
					}
				}
			}

		val missingActorCount: Int =
			trueUnion.count(x => !detectedUnion.contains(x))

		val numberOfImposters: Int =
			detectedUnion.count(x => !trueUnion.contains(x))

		val lostActorCount: Int =
			trueUnion.count(x => !recoveredClean.contains(x))

		val prcActorRecovery: Double =
			if (trueUnion.isEmpty) 0.0 else recoveredClean.size.toDouble / trueUnion.size.toDouble

		var prcActorsLostSingleClique: Double = 0.0
		var totalCliquesLost: Int = 0
		trueSets.foreach { t =>
			if (t.nonEmpty) {
				val rec: Int = t.count(recoveredClean.contains)
				if (rec == 0) totalCliquesLost += 1
				val lostFrac: Double = (t.size - rec).toDouble / t.size.toDouble
				if (lostFrac > prcActorsLostSingleClique) prcActorsLostSingleClique = lostFrac
			}
		}

		def intersectsSet(d: BitSet, t: Set[Int]): Boolean =
			d.exists(t.contains)

		var cleanlyFragmentedCliqueCount: Int = 0
		var poisenedFragmentedCliqueCount: Int = 0

		trueSets.zipWithIndex.foreach { case (t, cid) =>
			val intersecting: List[BitSet] = detected.filter(d => d.nonEmpty && intersectsSet(d, t))
			if (intersecting.length >= 2) {
				var allPure: Boolean = true
				var unionParts: Set[Int] = Set.empty[Int]

				intersecting.foreach { d =>
					val (ids, imposters) = trueIdsAndImposters(d)
					val pureThis: Boolean = (!imposters) && (ids.size == 1) && (ids.head == cid)
					if (!pureThis) allPure = false
					unionParts = unionParts ++ d.iterator.toSet
				}

				if (allPure && unionParts == t) {
					cleanlyFragmentedCliqueCount += 1
				} else {
					poisenedFragmentedCliqueCount += 1
				}
			}
		}

		def sizeStats(values: Vector[Int]): (Int, Int, Int, Int, Double, Int, Int, Int) = {
			if (values.isEmpty) (0, 0, 0, 0, 0.0, 0, 0, 0)
			else {
				val mn: Int = values.min
				val mx: Int = values.max
				val mnC: Int = values.count(_ == mn)
				val mxC: Int = values.count(_ == mx)
				val avg: Double = values.sum.toDouble / values.size.toDouble
				val aboveEq: Int = values.count(_.toDouble >= avg)
				val below: Int = values.count(_.toDouble < avg)
				val distinct: Int = values.distinct.size
				(mn, mnC, mx, mxC, avg, aboveEq, below, distinct)
			}
		}

		val trueSizes: Vector[Int] = trueSets.map(_.size)
		val (minSizeClique, minSizeCliqueCount, maxSizeClique, maxSizeCliqueCount,
			avgSizeClique, avgSizeCliqueAboveCount, avgSizeCliqueBelowCount, cliqueSizesCount) =
			sizeStats(trueSizes)

		val detSizes: Vector[Int] = detected.map(_.size).toVector
		val (detMinSizeClique, detMinSizeCliqueCount, detMaxSizeClique, detMaxSizeCliqueCount,
			detAvgSizeClique, detAvgSizeCliqueAboveCount, detAvgSizeCliqueBelowCount, detCliqueSizesCount) =
			sizeStats(detSizes)

		val headerFields: Vector[String] = Vector(
			"test_network",
			"total_count_true_cliques",
			"total_count_detected_cliques",
			"exact_true_cliques_recovered_count",
			"true_cliques_with_nonempty_subset_detected_count",
			"fake_clique_count",
			"merged_clique_count",
			"poisened_clique_count",
			"cleanly_fragmented_clique_count",
			"poisened_fragmented_clique_count",
			"lost_actor_count",
			"missing_actor_count",
			"number_of_imposters",
			"prc_actor_recovery",
			"prc_actors_lost_single_clique",
			"total_cliques_lost",
			"min_size_clique",
			"min_size_clique_count",
			"max_size_clique",
			"max_size_clique_count",
			"average_size_clique",
			"average_size_clique_above_count",
			"average_size_clique_below_count",
			"clique_sizes_count",
			"det_min_size_clique",
			"det_min_size_clique_count",
			"det_max_size_clique",
			"det_max_size_clique_count",
			"det_average_size_clique",
			"det_average_size_clique_above_count",
			"det_average_size_clique_below_count",
			"det_clique_sizes_count"
		)

		val rowValues: Vector[String] = Vector(
			folderName,
			totalCountTrueCliques.toString,
			totalCountDetectedCliques.toString,
			exactRecovered.toString,
			trueCliquesWithNonemptySubsetDetectedCount.toString,
			fakeCliqueCount.toString,
			mergedCliqueCount.toString,
			poisenedCliqueCount.toString,
			cleanlyFragmentedCliqueCount.toString,
			poisenedFragmentedCliqueCount.toString,
			lostActorCount.toString,
			missingActorCount.toString,
			numberOfImposters.toString,
			prcActorRecovery.toString,
			prcActorsLostSingleClique.toString,
			totalCliquesLost.toString,
			minSizeClique.toString,
			minSizeCliqueCount.toString,
			maxSizeClique.toString,
			maxSizeCliqueCount.toString,
			avgSizeClique.toString,
			avgSizeCliqueAboveCount.toString,
			avgSizeCliqueBelowCount.toString,
			cliqueSizesCount.toString,
			detMinSizeClique.toString,
			detMinSizeCliqueCount.toString,
			detMaxSizeClique.toString,
			detMaxSizeCliqueCount.toString,
			detAvgSizeClique.toString,
			detAvgSizeCliqueAboveCount.toString,
			detAvgSizeCliqueBelowCount.toString,
			detCliqueSizesCount.toString
		)

		val root: Path = projectRoot()
		val resultsDir: Path = root.resolve("experiment_results2")
		Files.createDirectories(resultsDir)
		val resultsPath: Path = resultsDir.resolve("scala_results_algo_performance")

		val headerLine: String = headerFields.mkString(",") + "\n"
		val rowLine: String = rowValues.mkString(",") + "\n"

		val writeHeader: Boolean = !Files.exists(resultsPath)

		if (writeHeader) {
			Files.write(
				resultsPath,
				headerLine.getBytes(StandardCharsets.UTF_8),
				java.nio.file.StandardOpenOption.CREATE,
				java.nio.file.StandardOpenOption.APPEND
			)
		}

		Files.write(
			resultsPath,
			rowLine.getBytes(StandardCharsets.UTF_8),
			java.nio.file.StandardOpenOption.CREATE,
			java.nio.file.StandardOpenOption.APPEND
		)

		println(headerFields.zip(rowValues).map { case (k, v) => s"$k:$v" }.mkString(" "))
	}


	private def masterComponentsIterative(n: Int, counts: EdgeCounts5, kThreshold: Int): List[BitSet] = {
		@tailrec
		def loop(cliqueSize: Int, acc: List[BitSet]): List[BitSet] = {
			if (cliqueSize <= 5) acc
			else {
				val t0: Int = math.max(4, (cliqueSize + 1) / 2)
				val s0: Int = math.max(2, t0 - 1)

				val forest: List[BitSet] =
					GraphAlgorithms5.componentsAfterThresholdTPruneSPrune(n, counts, kThreshold, t0, s0)

				if (forest.nonEmpty) {
					val kill: BitSet = forest.foldLeft(BitSet.empty)(_ | _)
					clearIncidentEdgesInPlace(counts, n, kill)
					loop(cliqueSize / 2, acc ++ forest)
				} else {
					loop(cliqueSize / 2, acc)
				}
			}
		}

		loop(n / 2, List.empty)
	}

	def main(args: Array[String]): Unit = {
		val kThreshold: Int = 4
		val countsChunkSize: Int = 1 << 27
		val layers: Int = 10

		//change this dir to point to your custom test suite of test networks
		val baseDir: Path = projectRoot().resolve("clique_detection_test_networks")
		if (!Files.exists(baseDir)) {
			println("No multiplex folders found in test_networks")
			return
		}

		val folders: Vector[(String, Path, Int, Int, Double, Double)] =
			Files
				.list(baseDir)
				.iterator()
				.asScala
				.map(p => (p.getFileName.toString, p))
				.filter { case (name, p) => Files.isDirectory(p) && name.endsWith(":multiplex") }
				.map { case (name, p) =>
					val (seed, n, pTrue, pFalse) = parseFolderName(name)
					(name, p, seed, n, pTrue, pFalse)
				}
				.toVector
				.sortBy { case (_, _, seed, n, pTrue, pFalse) => (seed, n, pTrue, pFalse) }

		if (folders.isEmpty) {
			println("No multiplex folders found in test_networks")
			return
		}

		folders.foreach { case (folderName, folderPath, seed, n, pTrue, pFalse) =>
			println("===============================================")
			println(s"multiplex_folder=$folderName")
			println(s"parsed_seed=$seed parsed_network_size=$n parsed_proba_true_pos=$pTrue parsed_proba_false_pos=$pFalse")

			val t0Load: Long = System.nanoTime()
			val multiplex: Vector[SymPackedAdjacencyLayer5] = loadLayers(folderPath, n, layers)
			val t1Load: Long = System.nanoTime()
			val loadSeconds: Double = (t1Load - t0Load).toDouble / 1e9

			val t0Flat: Long = System.nanoTime()
			val counts: EdgeCounts5 = flattenLayers(multiplex, countsChunkSize)
			val t1Flat: Long = System.nanoTime()
			val flatSeconds: Double = (t1Flat - t0Flat).toDouble / 1e9

			val t0Algo: Long = System.nanoTime()
			val forestAll: List[BitSet] = masterComponentsIterative(n, counts, kThreshold)
			val forest: List[BitSet] = dedupCliques(forestAll)
			val t1Algo: Long = System.nanoTime()
			val algoSeconds: Double = (t1Algo - t0Algo).toDouble / 1e9

			val t0Cliq: Long = System.nanoTime()
			val trueCliques: Vector[Vector[Int]] = loadTrueCliques(folderPath)
			val t1Cliq: Long = System.nanoTime()
			val loadTrueSeconds: Double = (t1Cliq - t0Cliq).toDouble / 1e9

			val t0Cmp: Long = System.nanoTime()
			
			analyzeDetectionVsTruth(
				folderName,
				forest, 
				trueCliques)

			val t1Cmp: Long = System.nanoTime()
			val cmpSeconds: Double = (t1Cmp - t0Cmp).toDouble / 1e9

			// ----------------------------
			// Timing summary
			// ----------------------------
			val resultsDir: Path = projectRoot().resolve("experiment_results2")
			Files.createDirectories(resultsDir)
			val timePath: Path = resultsDir.resolve("scala_time_performance")

			val timeHeaderFields: Vector[String] = Vector(
				"test_network",
				"timing_load_layers_seconds",
				"timing_flatten_seconds",
				"timing_algorithm_seconds",
				"timing_load_true_cliques_seconds",
				"timing_compare_seconds"
			)

			val timeRowValues: Vector[String] = Vector(
				folderName,
				loadSeconds.toString,
				flatSeconds.toString,
				algoSeconds.toString,
				loadTrueSeconds.toString,
				cmpSeconds.toString
			)

			val timeHeaderLine: String = timeHeaderFields.mkString(",") + "\n"
			val timeRowLine: String = timeRowValues.mkString(",") + "\n"

			val writeTimeHeader: Boolean = !Files.exists(timePath)

			if (writeTimeHeader) {
				Files.write(
					timePath,
					timeHeaderLine.getBytes(StandardCharsets.UTF_8),
					java.nio.file.StandardOpenOption.CREATE,
					java.nio.file.StandardOpenOption.APPEND
				)
			}

			Files.write(
				timePath,
				timeRowLine.getBytes(StandardCharsets.UTF_8),
				java.nio.file.StandardOpenOption.CREATE,
				java.nio.file.StandardOpenOption.APPEND
			)

			println(timeHeaderFields.mkString(","))

		}
	}
}
