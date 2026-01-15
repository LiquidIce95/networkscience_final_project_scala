import scala.util.Random
import scala.collection.mutable
import scala.collection.immutable.BitSet
import scala.annotation.tailrec

/**
  * Symmetric packed adjacency for a simple undirected graph on n vertices.
  *
  * Storage model:
  * - Vertices are indexed 0..n-1.
  * - Only the upper triangle (i < j) is stored (since A is symmetric, A_ij = A_ji).
  * - Each possible edge (i,j) with i<j is mapped to a bit index k in [0, pairs).
  * - Bits are packed into 64-bit words (Long), so word index is (k >>> 6) and bit index is (k & 63).
  *
  * This is memory-efficient: O(n^2) bits rather than O(n^2) booleans.
  *
  * @param n number of vertices
  */
final class SymPackedAdjacencyLayer5(val n: Int) {

	/**
	  * Number of undirected edges without self-loops:
	  * pairs = C(n,2) = n(n-1)/2
	  */
	private val pairs: Long = n.toLong * (n.toLong - 1L) / 2L

	/**
	  * Number of 64-bit words needed to store `pairs` bits:
	  * words = ceil(pairs / 64).
	  *
	  * Implementation detail:
	  * - (pairs + 63) rounds up to the next multiple of 64
	  * - >>> 6 is division by 64 (unsigned shift right by 6)
	  */
	private val words: Int = ((pairs + 63L) >>> 6).toInt

	/**
	  * Packed bitset of length `pairs` (conceptually), stored as `words` many 64-bit chunks.
	  * Initially all bits are 0 (no edges set).
	  * we map nodes i,j to an bit index k , via the getEdge function
	  */
	private val data: Array[Long] = new Array[Long](words)

	/** Number of possible edges (bits) stored. */
	def rawPairs: Long = pairs

	/**
	  * Exposes the internal packed storage.
	  * Note: this returns the actual backing array (mutable), not a copy.
	  */
	def rawData: Array[Long] = data

	/**
	  * Starting bit index k for the row i of the upper-triangular adjacency enumeration.
	  *
	  * Enumeration order is:
	  * (0,1),(0,2),...,(0,n-1),(1,2),(1,3),...,(1,n-1),...,(n-2,n-1)
	  *
	  * Row i contains edges (i, i+1), (i, i+2), ..., (i, n-1), so its length is (n-1-i).
	  *
	  * rowOffset(i) = sum_{r=0}^{i-1} (n-1-r)
	  *              = i(n-1) - i(i-1)/2
	  */
	def rowOffset(i: Int): Long =
		i.toLong * (n.toLong - 1L) - (i.toLong * (i.toLong - 1L)) / 2L

	/**
	  * Map an edge (i,j) with i<j to its packed bit index k.
	  *
	  * Precondition: 0 <= i < j < n.
	  *
	  * k(i,j) = rowOffset(i) + (j - i - 1)
	  * @return the bit index k
	  */
	def getEdge(i: Int, j: Int): Long =
		rowOffset(i) + (j - i - 1)

	/**
	  * Read the boolean value of the packed bit at index k.
	  *
	  * k is a bit index in [0, pairs).
	  * It is split as:
	  * - w = floor(k/64)  (word index)
	  * - b = k mod 64     (bit position within that word)
	  */
	def getAt(k: Long): Boolean = {
		val w: Int = (k >>> 6).toInt
		val b: Int = (k & 63L).toInt
		((data(w) >>> b) & 1L) == 1L
	}

	/** Clear all edges in this layer (set all bits to 0). */
	def clear(): Unit =
		java.util.Arrays.fill(data, 0L)
}

/**
  * Counts, for each possible undirected edge k in [0, m), how many layers contain that edge.
  *
  * Storage is chunked to avoid allocating a single giant array when m is huge.
  * Each counter is a Byte interpreted as unsigned (0..255).
  *
  * @param m total number of possible edges (usually C(n,2))
  * @param chunkSize number of counters per chunk (Array[Byte])
  */
final class EdgeCounts5(val m: Long, val chunkSize: Int) {

	/**
	  * chunks(ci) is a Byte-array storing a contiguous range of k-values.
	  * The last chunk may be shorter if m is not a multiple of chunkSize.
	  */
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

	/** Which chunk contains edge-index k. */
	private def chunkIndex(k: Long): Int =
		(k / chunkSize.toLong).toInt

	/** Offset within the chunk for edge-index k. */
	private def chunkOffset(k: Long): Int = {
		val ci: Int = chunkIndex(k)
		(k - ci.toLong * chunkSize.toLong).toInt
	}

	/**
	  * Increment count for edge-index k.
	  * Counter is stored in unsigned-byte semantics (0..255).
	  */
	def inc(k: Long): Unit = {
		val ci: Int = chunkIndex(k)
		val off: Int = chunkOffset(k)
		val v: Int = chunks(ci)(off) & 0xFF
		chunks(ci)(off) = (v + 1).toByte
	}

	/** Read count for edge-index k as an unsigned int in [0,255]. */
	def get(k: Long): Int = {
		val ci: Int = chunkIndex(k)
		val off: Int = chunkOffset(k)
		chunks(ci)(off) & 0xFF
	}
}

object GraphAlgorithms5 {

	/**
	  * DSU / Union-Find for connected components.
	  * Used after pruning to extract connected components of the remaining graph.
	  */
	private final class DSU5(val n: Int) {
		private val parent: Array[Int] = Array.tabulate(n)(i => i)
		private val rank: Array[Int] = new Array[Int](n)

		/**
		  * Find representative with path compression.
		  * Implemented via:
		  * - root(): climb parent pointers
		  * - compress(): re-point nodes on the path to the root
		  */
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

		/** Union by rank. */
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

	/**
	  * CSR (Compressed Sparse Row) representation for an undirected graph:
	  * - offset(v) .. offset(v+1)-1 are indices into `nbrs` storing neighbors of v.
	  */
	private final case class CSR5(offset: Array[Int], nbrs: Array[Int])

	/**
	  * Build CSR from an edge list (u[e], v[e]) with degrees deg[v].
	  * Assumes deg is correct: sum(deg) = 2|E|.
	  */
	private def buildCSR5(n: Int, u: Array[Int], v: Array[Int], deg: Array[Int]): CSR5 = {
		val offset: Array[Int] =
			deg.scanLeft(0)(_ + _)

		val nbrs: Array[Int] =
			new Array[Int](offset(n))

		val writePos: Array[Int] =
			offset.clone()

		// Add both directions (undirected graph).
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

	/**
	  * Sort neighbor lists in CSR.
	  * Required for linear-time intersection counting via two pointers.
	  */
	private def sortCSRNeighbors5(n: Int, csr: CSR5): Unit = {
		(0 until n).foreach { v =>
			val a: Int = csr.offset(v)
			val b: Int = csr.offset(v + 1)
			if (b - a > 1) java.util.Arrays.sort(csr.nbrs, a, b)
		}
	}

	/**
	  * Build a simple graph by thresholding the multiplex edge-counts.
	  *
	  * Input: counts[k] = number of layers where edge k is present.
	  * Keep edge k iff counts[k] >= kThreshold.
	  *
	  * Output:
	  * - u,v: edge list of the thresholded graph
	  * - deg: degree array for CSR construction
	  */
	private def buildThresholdedEdges5(
		n: Int,
		counts: EdgeCounts5,
		kThreshold: Int
	): (Array[Int], Array[Int], Array[Int]) = {
		val uBuf: mutable.ArrayBuffer[Int] = mutable.ArrayBuffer.empty[Int]
		val vBuf: mutable.ArrayBuffer[Int] = mutable.ArrayBuffer.empty[Int]
		val deg: Array[Int] = new Array[Int](n)

		// Iterate edges in the same k-order as SymPackedAdjacencyLayer5: i<j upper triangle.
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

	/**
	  * Compute the t-core vertex survival mask (classic k-core peeling).
	  *
	  * alive(v)=true iff v remains after iteratively deleting vertices with degree < t.
	  * Complexity: O(n + m) for CSR.
	  */
	private def tCoreAlive5(n: Int, csr: CSR5, deg0: Array[Int], t: Int): Array[Boolean] = {
		val alive: Array[Boolean] = Array.fill(n)(true)
		val deg: Array[Int] = deg0.clone()

		// Initialize queue with all vertices currently below threshold.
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

	/**
	  * Filter an edge list by keeping only edges with both endpoints alive.
	  * Also recompute degrees for the filtered graph.
	  */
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

	/**
	  * Count intersection size |N(a) ∩ N(b)| in a sorted neighbor array segment.
	  * Two-pointer merge over sorted neighbor lists.
	  */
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

	/**
	  * Triangle-support pruning (edge support pruning).
	  *
	  * For each edge (a,b), compute s = |N(a) ∩ N(b)| in the current graph (CSR).
	  * Keep edge iff s >= sMin.
	  *
	  * This is a standard “support” filter: edges must participate in enough triangles.
	  */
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

	/**
	  * Pipeline:
	  *
	  * 1) Threshold multiplex counts: keep edges appearing in >= kThreshold layers.
	  * 2) t-core prune (vertex degree threshold t) on thresholded graph.
	  * 3) Optional edge support prune: keep edges with >= sMin common neighbors.
	  * 4) t-core prune again (because support pruning can reduce degrees).
	  * 5) Extract connected components of the final pruned graph as BitSets.
	  *
	  * Returned components are intended to correspond to dense subgraphs / planted cliques.
	  */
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

		// 1) Threshold counts to build an initial sparse edge list.
		val (u0: Array[Int], v0: Array[Int], deg0: Array[Int]) =
			buildThresholdedEdges5(n, counts, kThreshold)

		// CSR for t-core peeling.
		val csr0: CSR5 =
			buildCSR5(n, u0, v0, deg0)

		// 2) Vertex pruning by t-core.
		val alive0: Array[Boolean] =
			tCoreAlive5(n, csr0, deg0, t)

		// Keep only edges among surviving vertices.
		val (u1: Array[Int], v1: Array[Int], deg1: Array[Int]) =
			filterEdgesByAlive5(n, u0, v0, alive0)

		// CSR for support computations.
		val csr1: CSR5 =
			buildCSR5(n, u1, v1, deg1)

		// Needed for intersection counting.
		sortCSRNeighbors5(n, csr1)

		// 3) Edge pruning by triangle support (optional).
		val (u2: Array[Int], v2: Array[Int], deg2: Array[Int]) =
			if (sMin == 0) (u1, v1, deg1) else sPruneEdges5(n, u1, v1, csr1, sMin)

		// CSR for second t-core pruning.
		val csr2: CSR5 =
			buildCSR5(n, u2, v2, deg2)

		// 4) Re-run t-core after support pruning.
		val alive2: Array[Boolean] =
			tCoreAlive5(n, csr2, deg2, t)

		// 5) Connected components on the final edge set restricted to alive2.
		val dsu: DSU5 =
			new DSU5(n)

		u2.indices.foreach { e =>
			val a: Int = u2(e)
			val b: Int = v2(e)
			if (alive2(a) && alive2(b)) dsu.union(a, b)
		}

		// Collect vertices by DSU root into mutable BitSets.
		val comps: mutable.HashMap[Int, mutable.BitSet] =
			new mutable.HashMap[Int, mutable.BitSet]()

		(0 until n).foreach { i =>
			if (alive2(i)) {
				val r: Int = dsu.find(i)
				val bs: mutable.BitSet = comps.getOrElseUpdate(r, mutable.BitSet.empty)
				bs.add(i)
			}
		}

		// Convert to immutable BitSet for output stability.
		comps.valuesIterator
			.filter(_.nonEmpty)
			.map(bs => BitSet.fromBitMask(bs.toBitMask))
			.toList
	}
}

object Main5 extends App {

	/** Bernoulli(p) sampler. */
	def sampleBit(rng: Random, p: Float): Boolean =
		rng.nextFloat() < p

	/** Base seed; each layer uses (baseSeed + layer) for reproducibility. */
	val baseSeed: Long = 165L

	/** Number of multiplex layers. */
	val layers: Int = 10

	/** Number of vertices in the global network. */
	val network_size: Int = 2 * math.pow(10, 4).toInt

	/**
	  * Edge presence probabilities per layer:
	  * - inside planted clique: proba_true_pos
	  * - outside / across cliques: proba_false_neg
	  *
	  * Note: naming is “signal present” vs “background present”, not statistical FN/TP in the classifier sense.
	  */
	val proba_true_pos: Float = 0.51f
	val proba_false_neg: Float = 0.1f

	/**
	  * Ground truth planted cliques (assumed disjoint).
	  * Each array is a vertex set; within each layer, edges inside the clique are sampled with higher p.
	  */
	val cliques: Array[Array[Int]] =
		Array(
			Array(0, 1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12, 13, 14, 15, 16, 17, 18, 19, 20, 21, 22, 23, 24, 25, 26, 27, 28, 29, 30, 31, 32, 33, 34, 35, 36, 37, 38, 39, 40, 41, 42, 43, 44, 45, 46, 47, 48, 49, 50, 51, 52, 53, 54, 55, 56, 57, 58, 59, 60),
			Array(80, 81, 82, 83, 84, 85, 86, 87, 88, 89, 90, 91, 92, 93, 94, 95, 96, 97, 98, 99, 100, 101, 102, 103, 104, 105, 106, 107, 108, 109, 110, 111, 112, 113, 114, 115, 116, 117, 118, 119, 120, 121, 122, 123, 124, 125, 126, 127, 128, 129, 130, 131, 132, 133, 134, 135, 136, 137, 138, 139, 140),
			Array(141, 142, 143, 144, 145, 146, 147, 148, 149, 150, 151, 152, 153, 154, 155, 156, 157, 158, 159, 160, 161, 162, 163, 164, 165, 166, 167, 168, 169, 170, 171, 172, 173, 174, 175, 176, 177, 178, 179, 180, 181, 182, 183, 184, 185, 186, 187, 188, 189, 190, 191, 192, 193, 194, 195, 196, 197, 198, 199, 200),
			Array(202, 203, 204, 205, 206, 207, 208, 209, 210, 211, 212, 213, 214, 215, 216, 217, 218, 219, 220, 221, 222, 223, 224, 225, 226, 227, 228, 229, 230, 231, 232, 233, 234, 235, 236, 237, 238, 239, 240, 241, 242, 243, 244, 245, 246, 247, 248, 249, 250, 251, 252),
			Array(300, 301, 302, 303, 304, 305, 306, 307, 308, 309, 310, 311, 312, 313, 314, 315, 316, 317, 318, 319, 320, 321, 322, 323, 324, 325, 326, 327, 328, 329, 330, 331, 332, 333, 334, 335, 336, 337, 338, 339, 340, 341, 342, 343, 344, 345, 346, 347, 348, 349, 350, 351, 352, 353, 354, 355, 356, 357, 358, 359, 360),
			Array(390, 391, 392, 393, 394, 395, 396, 397, 398, 399, 400, 401, 402, 403, 404, 405, 406, 407, 408, 409, 410, 411, 412, 413, 414, 415, 416, 417, 418, 419, 420, 421, 422, 423, 424, 425, 426, 427, 428, 429, 430, 431, 432, 433, 434, 435, 436, 437, 438, 439, 440, 441, 442, 443, 444, 445)
		)

	/**
	  * cliqueMembership(v) = clique index if v is in a planted clique, else -1.
	  * Enforces disjointness via require(m(v) == -1).
	  */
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

	/**
	  * Algorithm parameters:
	  * - kThreshold: minimum number of layers supporting an edge
	  * - tPrune: minimum degree in t-core peeling
	  * - sPrune: minimum triangle support per edge
	  */
	val kThreshold: Int = 4
	val tPrune: Int = 25
	val sPrune: Int = 20

	/**
	  * Allocate multiplex layers. Each layer starts empty (all bits 0),
	  * then we set bits according to the sampling model below.
	  */
	val multiplex_network: Array[SymPackedAdjacencyLayer5] =
		Array.tabulate(layers)(_ => new SymPackedAdjacencyLayer5(network_size))

	/**
	  * Generate each multiplex layer as a random graph:
	  * - for each i<j:
	  *   - if i and j are in the same planted clique => sample with proba_true_pos
	  *   - else => sample with proba_false_neg
	  *
	  * Edges are written directly into the packed bitset by mutating the layer’s backing array.
	  */
	(0 until layers).foreach { layer =>
		val rng: Random = new Random(baseSeed + layer.toLong)
		val L: SymPackedAdjacencyLayer5 = multiplex_network(layer)
		val data: Array[Long] = L.rawData

		(0 until network_size).foreach { i =>
			// foldLeft accumulator k tracks the packed bit-index for edges (i,j) as j increases.
			// we use foldLeft ot make performance gains
			(i + 1 until network_size).foldLeft(L.rowOffset(i)) { (k: Long, j: Int) =>
				val ci: Int = cliqueMembership(i)
				val cj: Int = cliqueMembership(j)
				val inSameClique: Boolean = (ci >= 0) && (ci == cj)

				val p: Float = if (inSameClique) proba_true_pos else proba_false_neg
				val v: Boolean = sampleBit(rng, p)

				// If edge is present, set the corresponding bit in packed array.
				if (v) {
					val w: Int = (k >>> 6).toInt
					val b: Int = (k & 63L).toInt
					data(w) = data(w) | (1L << b)
				}

				// Next edge (i, j+1) corresponds to k+1.
				k + 1L
			}
		}
	}

	/** Total number of possible undirected edges in the packed indexing. */
	val m: Long = multiplex_network(0).rawPairs

	/**
	  * EdgeCounts5 stores, for each packed edge index k, how many layers contained that edge.
	  * chunkSize = 2^27 counters per chunk.
	  */
	val counts: EdgeCounts5 = new EdgeCounts5(m, 1 << 27)

	/**
	  * Increment counts for all set bits in a 64-bit word x0.
	  *
	  * - numberOfTrailingZeros gives index of the least significant set bit.
	  * - x & (x-1) clears the least significant set bit.
	  *
	  * base = (wordIndex * 64) is the global bit offset for this word.
	  */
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

	/**
	  * Accumulate multiplex support counts:
	  * for each layer, for each 64-bit word, increment counts for each set bit.
	  */
	(0 until layers).foreach { layer =>
		val data: Array[Long] = multiplex_network(layer).rawData
		data.zipWithIndex.foreach { case (word: Long, w: Int) =>
			incSetBits5(word, w.toLong * 64L, m, counts)
		}
	}

	/**
	  * Run the pruning + component extraction pipeline to recover dense components.
	  */
	val forest: List[BitSet] =
		GraphAlgorithms5.componentsAfterThresholdTPruneSPrune(
			network_size,
			counts,
			kThreshold,
			tPrune,
			sPrune
		)

	// Print recovered components.
	println(forest.length)

	forest.zipWithIndex.foreach { case (comp, idx) =>
		val nodes: Array[Int] = comp.iterator.toArray
		println(s"tree[$idx] size=${nodes.length}: ${nodes.mkString("{", ",", "}")}")
	}

	/**
	  * Exact match check: recovered component equals the ground-truth clique set.
	  * (Order-independent; compares by membership.)
	  */
	def isExactCliqueSet(found: BitSet, truth: Array[Int]): Boolean =
		(found.size == truth.length) && truth.forall(found.contains)

	/** Every ground-truth clique is recovered by some component. */
	val allTruthRecovered: Boolean =
		cliques.forall(c => forest.exists(comp => isExactCliqueSet(comp, c)))

	/** Every recovered component corresponds to some ground-truth clique (no spurious components). */
	val noFakeCliques: Boolean =
		forest.forall(comp => cliques.exists(c => isExactCliqueSet(comp, c)))

	val ok: Boolean = allTruthRecovered && noFakeCliques
	println(ok)

	if (!ok) {
		println(s"allTruthRecovered=$allTruthRecovered")
		println(s"noFakeCliques=$noFakeCliques")
	}
}
