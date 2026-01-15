error id: file://<WORKSPACE>/hello-world/src/main/scala/Main.scala:scala/Float#
file://<WORKSPACE>/hello-world/src/main/scala/Main.scala
empty definition using pc, found symbol in pc: 
found definition using semanticdb; symbol scala/Float#
empty definition using fallback
non-local guesses:

offset: 3492
uri: file://<WORKSPACE>/hello-world/src/main/scala/Main.scala
text:
```scala
import scala.util.Random
import scala.collection.mutable
import scala.collection.immutable.BitSet

final class SymPackedAdjacencyLayer(val n: Int) {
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

	def setAt(k: Long, value: Boolean): Unit = {
		val w: Int = (k >>> 6).toInt
		val b: Int = (k & 63L).toInt
		val m: Long = 1L << b
		if (value) data(w) = data(w) | m
		else data(w) = data(w) & ~m
	}

	def clear(): Unit =
		java.util.Arrays.fill(data, 0L)
}

final class EdgeCounts(val m: Long, val chunkSize: Int) {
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

	private def chunkOffset(k: Long): Int =
		(k - chunkIndex(k).toLong * chunkSize.toLong).toInt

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

	def chunkCount: Int = chunks.length
	def chunk(ci: Int): Array[Byte] = chunks(ci)
}

object GraphAlgorithms {
	private final class DSU(val n: Int) {
		private val parent: Array[Int] = Array.tabulate(n)(i => i)
		private val rank: Array[Int] = new Array[Int](n)

		def find(x: Int): Int = {
			var a: Int = x
			while (parent(a) != a) a = parent(a)
			var b: Int = x
			while (parent(b) != b) {
				val p: Int = parent(b)
				parent(b) = a
				b = p
			}
			a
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
		counts: EdgeCounts,
		kThreshold: Int,
		gamma: Int
	): List[BitSet] = {
		assert(kThreshold >= 1)
		assert(gamma >= 2)

		val dsu: DSU = new DSU(n)

		var i: Int = 0
		var edgeIndex: Long = 0L
		while (i < n) {
			var j: Int = i + 1
			while (j < n) {
				if (counts.get(edgeIndex) >= kThreshold) dsu.union(i, j)
				edgeIndex += 1L
				j += 1
			}
			i += 1
		}

		val comps: mutable.HashMap[Int, mutable.BitSet] =
			new mutable.HashMap[Int, mutable.BitSet]()

		var v: Int = 0
		while (v < n) {
			val r: Int = dsu.find(v)
			val bs: mutable.BitSet = comps.getOrElseUpdate(r, mutable.BitSet.empty)
			bs.add(v)
			v += 1
		}

		comps.valuesIterator
			.filter(bs => bs.size >= gamma)
			.map(bs => BitSet.fromBitMask(bs.toBitMask))
			.toList
	}
}

object Main extends App {
	def sampleBit(rng: Random, p: Float): Boolean =
		rng.nextFloat() < p

	val baseSeed: Long = 150L

	val layers: Int = 10
	val network_size: Int = math.pow(10, 4).toInt

	val proba_true_pos: Float@@ = 0.51f
	val proba_false_neg: Float = 0.001f

	val cliqueSize: Int = 10

	val kThreshold: Int = 3
	val gamma: Int = 10

	val multiplex_network: Array[SymPackedAdjacencyLayer] =
		Array.tabulate(layers)(_ => new SymPackedAdjacencyLayer(network_size))

	var layer: Int = 0
	while (layer < layers) {
		val rng: Random = new Random(baseSeed + layer.toLong)
		val L: SymPackedAdjacencyLayer = multiplex_network(layer)
		val data: Array[Long] = L.rawData

		var i: Int = 0
		while (i < network_size) {
			var k: Long = L.rowOffset(i)
			var j: Int = i + 1
			while (j < network_size) {
				val inClique: Boolean = (i < cliqueSize) && (j < cliqueSize)
				val p: Float = if (inClique) proba_true_pos else proba_false_neg
				val v: Boolean = sampleBit(rng, p)

				if (v) {
					val w: Int = (k >>> 6).toInt
					val b: Int = (k & 63L).toInt
					data(w) = data(w) | (1L << b)
				}

				k += 1L
				j += 1
			}
			i += 1
		}

		layer += 1
	}

	val m: Long = multiplex_network(0).rawPairs
	val counts: EdgeCounts = new EdgeCounts(m, 1 << 27)

	layer = 0
	while (layer < layers) {
		val data: Array[Long] = multiplex_network(layer).rawData
		var w: Int = 0
		var base: Long = 0L
		while (w < data.length) {
			var x: Long = data(w)
			while (x != 0L) {
				val b: Int = java.lang.Long.numberOfTrailingZeros(x)
				val k: Long = base + b.toLong
				if (k < m) counts.inc(k)
				x = x & (x - 1L)
			}
			w += 1
			base += 64L
		}
		layer += 1
	}

	val forest: List[BitSet] =
		GraphAlgorithms.connectedComponentsThresholded(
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
		forest.exists(comp => comp.size == 100 && comp.min == 0 && comp.max == 99)

	println(s"clique_component_is_exactly_0_to_99=$cliqueOk")

}

```


#### Short summary: 

empty definition using pc, found symbol in pc: 