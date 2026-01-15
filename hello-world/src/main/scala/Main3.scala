import scala.util.Random
import scala.collection.mutable
import scala.collection.immutable.BitSet
import scala.annotation.tailrec

final class SymPackedAdjacencyLayer3(val n: Int) {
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

final class EdgeCounts3(val m: Long, val chunkSize: Int) {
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

object GraphAlgorithms3 {
	private final class DSU3(val n: Int) {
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

	private final case class CSR3(offset: Array[Int], nbrs: Array[Int])

	private def buildThresholdedEdges3(
		n: Int,
		counts: EdgeCounts3,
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

	private def buildCSR3(n: Int, u: Array[Int], v: Array[Int], deg: Array[Int]): CSR3 = {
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

		CSR3(offset, nbrs)
	}

	private def tCoreAlive3(n: Int, csr: CSR3, deg0: Array[Int], t: Int): Array[Boolean] = {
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

	def componentsAfterThresholdAndTPruning(
		n: Int,
		counts: EdgeCounts3,
		kThreshold: Int,
		t: Int
	): List[BitSet] = {
		assert(kThreshold >= 1)
		assert(t >= 1)

		val (u: Array[Int], v: Array[Int], deg: Array[Int]) =
			buildThresholdedEdges3(n, counts, kThreshold)

		val csr: CSR3 =
			buildCSR3(n, u, v, deg)

		val alive: Array[Boolean] =
			tCoreAlive3(n, csr, deg, t)

		val dsu: DSU3 =
			new DSU3(n)

		u.indices.foreach { e =>
			val a: Int = u(e)
			val b: Int = v(e)
			if (alive(a) && alive(b)) dsu.union(a, b)
		}

		val comps: mutable.HashMap[Int, mutable.BitSet] =
			new mutable.HashMap[Int, mutable.BitSet]()

		(0 until n).foreach { i =>
			if (alive(i)) {
				val r: Int = dsu.find(i)
				val bs: mutable.BitSet = comps.getOrElseUpdate(r, mutable.BitSet.empty)
				bs.add(i)
			}
		}

		comps.valuesIterator
			.map(bs => BitSet.fromBitMask(bs.toBitMask))
			.toList
	}
}

object Main3 extends App {
	def sampleBit(rng: Random, p: Float): Boolean =
		rng.nextFloat() < p

	val baseSeed: Long = 160L

	val layers: Int = 10
	val network_size: Int = 2*math.pow(10, 4).toInt

	val proba_true_pos: Float = 0.52f
	val proba_false_neg: Float = 0.02f

	val cliqueSize: Int = 8

	val kThreshold: Int = 4
	val tPrune: Int = 3

	val multiplex_network: Array[SymPackedAdjacencyLayer3] =
		Array.tabulate(layers)(_ => new SymPackedAdjacencyLayer3(network_size))

	(0 until layers).foreach { layer =>
		val rng: Random = new Random(baseSeed + layer.toLong)
		val L: SymPackedAdjacencyLayer3 = multiplex_network(layer)
		val data: Array[Long] = L.rawData

		(0 until network_size).foreach { i =>
			(i + 1 until network_size).foldLeft(L.rowOffset(i)) { (k: Long, j: Int) =>
				val inClique: Boolean = (i < cliqueSize) && (j < cliqueSize)
				val p: Float = if (inClique) proba_true_pos else proba_false_neg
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
	val counts: EdgeCounts3 = new EdgeCounts3(m, 1 << 27)

	@tailrec
	def incSetBits3(x0: Long, base: Long, m: Long, counts: EdgeCounts3): Unit = {
		if (x0 == 0L) ()
		else {
			val b: Int = java.lang.Long.numberOfTrailingZeros(x0)
			val k: Long = base + b.toLong
			if (k < m) counts.inc(k)
			incSetBits3(x0 & (x0 - 1L), base, m, counts)
		}
	}

	(0 until layers).foreach { layer =>
		val data: Array[Long] = multiplex_network(layer).rawData
		data.zipWithIndex.foreach { case (word: Long, w: Int) =>
			incSetBits3(word, w.toLong * 64L, m, counts)
		}
	}

	val forest: List[BitSet] =
		GraphAlgorithms3.componentsAfterThresholdAndTPruning(
			network_size,
			counts,
			kThreshold,
			tPrune
		)

	println(forest.length)

	forest.zipWithIndex.foreach { case (comp, idx) =>
		val nodes: Array[Int] = comp.iterator.toArray
		println(s"tree[$idx] size=${nodes.length}: ${nodes.mkString("{", ",", "}")}")
	}

	val cliqueOk: Boolean =
		forest.exists(comp => comp.size == cliqueSize && comp.min == 0 && comp.max == cliqueSize - 1)

	println(s"clique_component_is_exactly_0_to_${cliqueSize - 1}=$cliqueOk")
}
