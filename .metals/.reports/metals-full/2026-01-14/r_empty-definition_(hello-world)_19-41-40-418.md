error id: file://<WORKSPACE>/hello-world/src/main/scala/Main2.scala:scala/Long#
file://<WORKSPACE>/hello-world/src/main/scala/Main2.scala
empty definition using pc, found symbol in pc: 
found definition using semanticdb; symbol scala/Long#
empty definition using fallback
non-local guesses:

offset: 3271
uri: file://<WORKSPACE>/hello-world/src/main/scala/Main2.scala
text:
```scala
import scala.util.Random
import scala.collection.mutable
import scala.collection.immutable.BitSet
import scala.annotation.tailrec

final class SymPackedAdjacencyLayer2(val n: Int) {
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

final class EdgeCounts2(val m: Long, val chunkSize: Int) {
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

object GraphAlgorithms2 {
	private final class DSU2(val n: Int) {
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

	def connectedComponentsThresholded(
		n: Int,
		counts: EdgeCounts2,
		kThreshold: Int,
		gamma: Int
	): List[BitSet] = {
		assert(kThreshold >= 1)
		assert(gamma >= 2)

		val dsu: DSU2 = new DSU2(n)

		(0 until n).foldLeft(0L) { (edgeIndex0: Long, i: Int) =>
			(i + 1 until n).foldLeft(edgeIndex0) { (edgeIndex: Long, j: Int) =>
				if (counts.get(edgeIndex) >= kThreshold) dsu.union(i, j)
				edgeIndex + 1L
			}
		}

		val comps: mutable.HashMap[Int, mutable.BitSet] =
			new mutable.HashMap[Int, mutable.BitSet]()

		(0 until n).foreach { v =>
			val r: Int = dsu.find(v)
			val bs: mutable.BitSet = comps.getOrElseUpdate(r, mutable.BitSet.empty)
			bs.add(v)
		}

		comps.valuesIterator
			.filter(bs => bs.size >= gamma)
			.map(bs => BitSet.fromBitMask(bs.toBitMask))
			.toList
	}
}

object Main2 extends App {
	def sampleBit(rng: Random, p: Float): Boolean =
		rng.nextFloat() < p

	val baseSeed: Long@@ = 164L

	val layers: Int = 10
	val network_size: Int = math.pow(10, 4).toInt

	val proba_true_pos: Float = 0.55f
	val proba_false_neg: Float = 0.01f

	val cliqueSize: Int = 10

	val kThreshold: Int = 6
	val gamma: Int = 10

	val multiplex_network: Array[SymPackedAdjacencyLayer2] =
		Array.tabulate(layers)(_ => new SymPackedAdjacencyLayer2(network_size))

	(0 until layers).foreach { layer =>
		val rng: Random = new Random(baseSeed + layer.toLong)
		val L: SymPackedAdjacencyLayer2 = multiplex_network(layer)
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
	val counts: EdgeCounts2 = new EdgeCounts2(m, 1 << 27)

	@tailrec
	def incSetBits2(x0: Long, base: Long, m: Long, counts: EdgeCounts2): Unit = {
		if (x0 == 0L) ()
		else {
			val b: Int = java.lang.Long.numberOfTrailingZeros(x0)
			val k: Long = base + b.toLong
			if (k < m) counts.inc(k)
			incSetBits2(x0 & (x0 - 1L), base, m, counts)
		}
	}

	(0 until layers).foreach { layer =>
		val data: Array[Long] = multiplex_network(layer).rawData
		data.zipWithIndex.foreach { case (word: Long, w: Int) =>
			incSetBits2(word, w.toLong * 64L, m, counts)
		}
	}

	val forest: List[BitSet] =
		GraphAlgorithms2.connectedComponentsThresholded(
			network_size,
			counts,
			kThreshold,
			gamma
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

```


#### Short summary: 

empty definition using pc, found symbol in pc: 