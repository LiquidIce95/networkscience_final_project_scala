import scala.util.Random
import java.nio.charset.StandardCharsets
import java.nio.file.{Files, Path, Paths, StandardOpenOption}

object TestNetworkGenerator extends App {

	private def projectRoot(): Path = {
		val cwd: Path = Paths.get(System.getProperty("user.dir")).toAbsolutePath
		if (cwd.getFileName.toString == "hello-world") cwd.getParent else cwd
	}

	private def sampleBit(rng: Random, p: Float): Boolean =
		rng.nextFloat() < p

	val baseSeed: Long = 228L
	val layers: Int = 10
	val network_size: Int = 1 * math.pow(10, 4).toInt

	val probaTruePosStr: String = "0.51"
	val probaFalsePosStr: String = "0.1"

	val proba_true_pos: Float = probaTruePosStr.toFloat
	val proba_false_pos: Float = probaFalsePosStr.toFloat

val cliques: Array[Array[Int]] =
	Array(

		(1472 until 1485).toArray,
		(1485 until 1494).toArray,
		(1494 until 1504).toArray,
		(1504 until 1515).toArray,
		(1515 until 1527).toArray,
		(1527 until 1540).toArray,
		(1540 until 1549).toArray,
		(1549 until 1559).toArray,
		(1559 until 1570).toArray,
		(1570 until 1582).toArray,
		(1582 until 1595).toArray,
		(1595 until 1604).toArray,
		(1604 until 1614).toArray,
		(1614 until 1625).toArray,
		(1625 until 1637).toArray,
		(1637 until 1650).toArray,
		(1650 until 1659).toArray,
		(1659 until 1669).toArray,
		(1669 until 1680).toArray,
		(1680 until 1692).toArray,
		(1692 until 1705).toArray,
		(1705 until 1714).toArray,
		(1714 until 1724).toArray,
		(1724 until 1735).toArray,
		(1735 until 1747).toArray,
		(1747 until 1760).toArray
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

	val folderName: String =
		s"${baseSeed}:${network_size}:${probaTruePosStr}:${probaFalsePosStr}:multiplex"

	val outDir: Path =
		projectRoot().resolve("test_networks").resolve(folderName)


	Files.createDirectories(outDir)
	
	val trueCliquesPath: Path =
		outDir.resolve("true_cliques.csv")

	val trueWriter = Files.newBufferedWriter(
		trueCliquesPath,
		StandardCharsets.UTF_8,
		StandardOpenOption.CREATE,
		StandardOpenOption.TRUNCATE_EXISTING,
		StandardOpenOption.WRITE
	)

	try {
		trueWriter.write("clique_id,node\n")
		cliques.zipWithIndex.foreach { case (c, idx) =>
			c.foreach { v =>
				trueWriter.write(idx.toString)
				trueWriter.write(",")
				trueWriter.write(v.toString)
				trueWriter.write("\n")
			}
		}
	} finally {
		trueWriter.close()
	}


	(0 until layers).foreach { layer =>
		val rng: Random = new Random(baseSeed + layer.toLong)

		val L: SymPackedAdjacencyLayer5 = new SymPackedAdjacencyLayer5(network_size)
		val data: Array[Long] = L.rawData

		val fileName: String =
			s"${baseSeed}:${network_size}:${probaTruePosStr}:${probaFalsePosStr}:${layer}"

		val outPath: Path =
			outDir.resolve(fileName)

		val writer = Files.newBufferedWriter(
			outPath,
			StandardCharsets.UTF_8,
			StandardOpenOption.CREATE,
			StandardOpenOption.TRUNCATE_EXISTING,
			StandardOpenOption.WRITE
		)

		try {
			writer.write("node_i,node_j\n")

			(0 until network_size).foreach { i =>
				var k: Long = L.rowOffset(i)
				(i + 1 until network_size).foreach { j =>
					val ci: Int = cliqueMembership(i)
					val cj: Int = cliqueMembership(j)
					val inSameClique: Boolean = (ci >= 0) && (ci == cj)

					val p: Float = if (inSameClique) proba_true_pos else proba_false_pos
					val v: Boolean = sampleBit(rng, p)

					if (v) {
						val w: Int = (k >>> 6).toInt
						val b: Int = (k & 63L).toInt
						data(w) = data(w) | (1L << b)
						writer.write(i.toString)
						writer.write(",")
						writer.write(j.toString)
						writer.write("\n")
					}

					k += 1L
				}
			}
		} finally {
			writer.close()
		}
	}

	println(outDir.toString)
}
