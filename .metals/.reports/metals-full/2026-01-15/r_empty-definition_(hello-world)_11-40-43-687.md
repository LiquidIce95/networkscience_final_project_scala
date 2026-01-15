error id: file://<WORKSPACE>/hello-world/src/main/scala/Main5.scala:scala/collection/BitSetOps#size().
file://<WORKSPACE>/hello-world/src/main/scala/Main5.scala
empty definition using pc, found symbol in pc: 
found definition using semanticdb; symbol scala/collection/BitSetOps#size().
empty definition using fallback
non-local guesses:

offset: 11133
uri: file://<WORKSPACE>/hello-world/src/main/scala/Main5.scala
text:
```scala
import scala.util.Random
import scala.collection.mutable
import scala.collection.immutable.BitSet
import scala.annotation.tailrec

final class SymPackedAdjacencyLayer5(val n: Int) {
	private val pairs: Long = n.toLong * (n.toLong - 1L) / 2L
	private val words: Int = ((pairs + 63L) >>> 6).toInt
	private val data: Array[Long] = new Array[Long](words)

	def rawPairs: Long = pairs
	def rawData: Array[Long] = data

	def rowOffset(i: Int): Long =
		i.toLong * (n.toLong - 1L) - (i.toLong * (i.toLong - 1L)) / 2L

	def getAt(k: Long): Boolean = {
		val w: Int = (k >>> 6).toInt
		val b: Int = (k & 63L).toInt
		((data(w) >>> b) & 1L) == 1L
	}

	def clear(): Unit =
		java.util.Arrays.fill(data, 0L)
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
		val ci: Int = chunkIndex(k)
		(k - ci.toLong * chunkSize.toLong).toInt
	}

	def inc(k: Long): Unit = {
		val ci: Int = chunkIndex(k)
		val off: Int = chunkOffset(k)
		val v: Int = chunks(ci)(off) & 0xFF
		chunks(ci)(off) = (v + 1).toByte
	}

	def get(k: Long): Int = {
		val ci: Int = chunkIndex(k)
		val off: Int = chunkOffset(k)
		chunks(ci)(off) & 0xFF
	}
}

object GraphAlgorithms5 {
	private final class DSU5(val n: Int) {
		private val parent: Array[Int] = Array.tabulate(n)(i => i)
		private val rank: Array[Int] = new Array[Int](n)

		def find(x: Int): Int = {
			@tailrec
			def root(a: Int): Int =
				if (parent(a) == a) a else root(parent(a))

			val r: Int = root(x)

			@tailrec
			def compress(a: Int): Unit =
				if (parent(a) == a) ()
				else {
					val p: Int = parent(a)
					parent(a) = r
					compress(p)
				}

			compress(x)
			r
		}

		def union(a: Int, b: Int): Unit = {
			val ra: Int = find(a)
			val rb: Int = find(b)
			if (ra != rb) {
				if (rank(ra) < rank(rb)) parent(ra) = rb
				else if (rank(ra) > rank(rb)) parent(rb) = ra
				else {
					parent(rb) = ra
					rank(ra) += 1
				}
			}
		}
	}

	private final case class CSR5(offset: Array[Int], nbrs: Array[Int])

	private def buildCSR5(n: Int, u: Array[Int], v: Array[Int], deg: Array[Int]): CSR5 = {
		val offset: Array[Int] =
			deg.scanLeft(0)(_ + _)

		val nbrs: Array[Int] =
			new Array[Int](offset(n))

		val writePos: Array[Int] =
			offset.clone()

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

	private def sortCSRNeighbors5(n: Int, csr: CSR5): Unit = {
		(0 until n).foreach { v =>
			val a: Int = csr.offset(v)
			val b: Int = csr.offset(v + 1)
			if (b - a > 1) java.util.Arrays.sort(csr.nbrs, a, b)
		}
	}

	private def buildThresholdedEdges5(
		n: Int,
		counts: EdgeCounts5,
		kThreshold: Int
	): (Array[Int], Array[Int], Array[Int]) = {
		val uBuf: mutable.ArrayBuffer[Int] = mutable.ArrayBuffer.empty[Int]
		val vBuf: mutable.ArrayBuffer[Int] = mutable.ArrayBuffer.empty[Int]
		val deg: Array[Int] = new Array[Int](n)

		(0 until n).foldLeft(0L) { (edgeIndex0: Long, i: Int) =>
			(i + 1 until n).foldLeft(edgeIndex0) { (edgeIndex: Long, j: Int) =>
				if (counts.get(edgeIndex) >= kThreshold) {
					uBuf += i
					vBuf += j
					deg(i) += 1
					deg(j) += 1
				}
				edgeIndex + 1L
			}
		}

		(uBuf.toArray, vBuf.toArray, deg)
	}

	private def tCoreAlive5(n: Int, csr: CSR5, deg0: Array[Int], t: Int): Array[Boolean] = {
		val alive: Array[Boolean] = Array.fill(n)(true)
		val deg: Array[Int] = deg0.clone()

		val q: mutable.ArrayDeque[Int] = mutable.ArrayDeque.empty[Int]
		(0 until n).foreach { i =>
			if (deg(i) < t) q.append(i)
		}

		@tailrec
		def loop(): Unit = {
			if (q.isEmpty) ()
			else {
				val v: Int = q.removeHead()
				if (!alive(v)) loop()
				else if (deg(v) >= t) loop()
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
					loop()
				}
			}
		}

		loop()
		alive
	}

	private def filterEdgesByAlive5(
		n: Int,
		u: Array[Int],
		v: Array[Int],
		alive: Array[Boolean]
	): (Array[Int], Array[Int], Array[Int]) = {
		val uBuf: mutable.ArrayBuffer[Int] = mutable.ArrayBuffer.empty[Int]
		val vBuf: mutable.ArrayBuffer[Int] = mutable.ArrayBuffer.empty[Int]
		val deg: Array[Int] = new Array[Int](n)

		u.indices.foreach { e =>
			val a: Int = u(e)
			val b: Int = v(e)
			if (alive(a) && alive(b)) {
				uBuf += a
				vBuf += b
				deg(a) += 1
				deg(b) += 1
			}
		}

		(uBuf.toArray, vBuf.toArray, deg)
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
		u: Array[Int],
		v: Array[Int],
		csr: CSR5,
		sMin: Int
	): (Array[Int], Array[Int], Array[Int]) = {
		val uBuf: mutable.ArrayBuffer[Int] = mutable.ArrayBuffer.empty[Int]
		val vBuf: mutable.ArrayBuffer[Int] = mutable.ArrayBuffer.empty[Int]
		val deg: Array[Int] = new Array[Int](n)

		u.indices.foreach { e =>
			val a: Int = u(e)
			val b: Int = v(e)

			val a0: Int = csr.offset(a)
			val a1: Int = csr.offset(a + 1)
			val b0: Int = csr.offset(b)
			val b1: Int = csr.offset(b + 1)

			val s: Int = intersectCount5(csr.nbrs, a0, a1, b0, b1, 0)

			if (s >= sMin) {
				uBuf += a
				vBuf += b
				deg(a) += 1
				deg(b) += 1
			}
		}

		(uBuf.toArray, vBuf.toArray, deg)
	}

	def componentsAfterThresholdTPruneSPrune(
		n: Int,
		counts: EdgeCounts5,
		kThreshold: Int,
		t: Int,
		sMin: Int
	): List[BitSet] = {
		assert(kThreshold >= 1)
		assert(t >= 1)
		assert(sMin >= 0)

		val (u0: Array[Int], v0: Array[Int], deg0: Array[Int]) =
			buildThresholdedEdges5(n, counts, kThreshold)

		val csr0: CSR5 =
			buildCSR5(n, u0, v0, deg0)

		val alive0: Array[Boolean] =
			tCoreAlive5(n, csr0, deg0, t)

		val (u1: Array[Int], v1: Array[Int], deg1: Array[Int]) =
			filterEdgesByAlive5(n, u0, v0, alive0)

		val csr1: CSR5 =
			buildCSR5(n, u1, v1, deg1)

		sortCSRNeighbors5(n, csr1)

		val (u2: Array[Int], v2: Array[Int], deg2: Array[Int]) =
			if (sMin == 0) (u1, v1, deg1) else sPruneEdges5(n, u1, v1, csr1, sMin)

		val csr2: CSR5 =
			buildCSR5(n, u2, v2, deg2)

		val alive2: Array[Boolean] =
			tCoreAlive5(n, csr2, deg2, t)

		val dsu: DSU5 =
			new DSU5(n)

		u2.indices.foreach { e =>
			val a: Int = u2(e)
			val b: Int = v2(e)
			if (alive2(a) && alive2(b)) dsu.union(a, b)
		}

		val comps: mutable.HashMap[Int, mutable.BitSet] =
			new mutable.HashMap[Int, mutable.BitSet]()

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

object Main5 extends App {
	def sampleBit(rng: Random, p: Float): Boolean =
		rng.nextFloat() < p

	val baseSeed: Long = 145L

	val layers: Int = 10
	val network_size: Int = 2 * math.pow(10, 4).toInt

	val proba_true_pos: Float = 0.52f
	val proba_false_neg: Float = 0.1f

	// Tester-defined disjoint cliques: each sub-array is one ground-truth clique (complete subgraph).
	// Assumed disjoint.
	val cliques: Array[Array[Int]] =
		Array(
			Array(0, 1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12, 13, 14, 15, 16, 17, 18, 19, 20, 21, 22, 23, 24, 25, 26, 27, 28, 29, 30, 31, 32, 33, 34, 35, 36, 37, 38, 39, 40, 41, 42, 43, 44, 45, 46, 47, 48, 49, 50, 51, 52, 53, 54, 55, 56, 57, 58, 59, 60),
            Array(80, 81, 82, 83, 84, 85, 86, 87, 88, 89, 90, 91, 92, 93, 94, 95, 96, 97, 98, 99, 100, 101, 102, 103, 104, 105, 106, 107, 108, 109, 110, 111, 112, 113, 114, 115, 116, 117, 118, 119, 120, 121, 122, 123, 124, 125, 126, 127, 128, 129, 130, 131, 132, 133, 134, 135, 136, 137, 138, 139, 140),
            Array(141, 142, 143, 144, 145, 146, 147, 148, 149, 150, 151, 152, 153, 154, 155, 156, 157, 158, 159, 160, 161, 162, 163, 164, 165, 166, 167, 168, 169, 170, 171, 172, 173, 174, 175, 176, 177, 178, 179, 180, 181, 182, 183, 184, 185, 186, 187, 188, 189, 190, 191, 192, 193, 194, 195, 196, 197, 198, 199, 200)
		)

	val cliqueMembership: Array[Int] = {
		val m: Array[Int] = Array.fill(network_size)(-1)
		cliques.zipWithIndex.foreach { case (c, idx) =>
			c.foreach { v =>
				require(v >= 0 && v < network_size)
				require(m(v) == -1)
				m(v) = idx
			}
		}
		m
	}

	val kThreshold: Int = 4
	val tPrune: Int = 15
	val sPrune: Int = 10

	val multiplex_network: Array[SymPackedAdjacencyLayer5] =
		Array.tabulate(layers)(_ => new SymPackedAdjacencyLayer5(network_size))

	(0 until layers).foreach { layer =>
		val rng: Random = new Random(baseSeed + layer.toLong)
		val L: SymPackedAdjacencyLayer5 = multiplex_network(layer)
		val data: Array[Long] = L.rawData

		(0 until network_size).foreach { i =>
			(i + 1 until network_size).foldLeft(L.rowOffset(i)) { (k: Long, j: Int) =>
				val ci: Int = cliqueMembership(i)
				val cj: Int = cliqueMembership(j)
				val inSameClique: Boolean = (ci >= 0) && (ci == cj)

				val p: Float = if (inSameClique) proba_true_pos else proba_false_neg
				val v: Boolean = sampleBit(rng, p)

				if (v) {
					val w: Int = (k >>> 6).toInt
					val b: Int = (k & 63L).toInt
					data(w) = data(w) | (1L << b)
				}

				k + 1L
			}
		}
	}

	val m: Long = multiplex_network(0).rawPairs
	val counts: EdgeCounts5 = new EdgeCounts5(m, 1 << 27)

	@tailrec
	def incSetBits5(x0: Long, base: Long, m: Long, counts: EdgeCounts5): Unit = {
		if (x0 == 0L) ()
		else {
			val b: Int = java.lang.Long.numberOfTrailingZeros(x0)
			val k: Long = base + b.toLong
			if (k < m) counts.inc(k)
			incSetBits5(x0 & (x0 - 1L), base, m, counts)
		}
	}

	(0 until layers).foreach { layer =>
		val data: Array[Long] = multiplex_network(layer).rawData
		data.zipWithIndex.foreach { case (word: Long, w: Int) =>
			incSetBits5(word, w.toLong * 64L, m, counts)
		}
	}

	val forest: List[BitSet] =
		GraphAlgorithms5.componentsAfterThresholdTPruneSPrune(
			network_size,
			counts,
			kThreshold,
			tPrune,
			sPrune
		)

	println(forest.length)

	forest.zipWithIndex.foreach { case (comp, idx) =>
		val nodes: Array[Int] = comp.iterator.toArray
		println(s"tree[$idx] size=${nodes.length}: ${nodes.mkString("{", ",", "}")}")
	}

	def isExactCliqueSet(found: BitSet, truth: Array[Int]): Boolean =
	(found.size@@ == truth.length) && truth.forall(found.contains)

    val allTruthRecovered: Boolean =
        cliques.forall(c => forest.exists(comp => isExactCliqueSet(comp, c)))

    val noFakeCliques: Boolean =
        forest.forall(comp => cliques.exists(c => isExactCliqueSet(comp, c)))

    val ok: Boolean = allTruthRecovered && noFakeCliques
    println(ok)

    if (!ok) {
        println(s"allTruthRecovered=$allTruthRecovered")
        println(s"noFakeCliques=$noFakeCliques")
    }


	println(ok)
}

```


#### Short summary: 

empty definition using pc, found symbol in pc: 