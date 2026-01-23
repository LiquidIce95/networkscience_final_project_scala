
import scala.util.Random
import java.nio.charset.StandardCharsets
import java.nio.file.{Files, Path, Paths, StandardOpenOption}
import scala.jdk.CollectionConverters._

object TestNetworkGenerator2 extends App {

	private def projectRoot(): Path = {
		val cwd: Path = Paths.get(System.getProperty("user.dir")).toAbsolutePath
		if (cwd.getFileName.toString == "hello-world") cwd.getParent else cwd
	}

	private def sampleBit(rng: Random, p: Float): Boolean =
		rng.nextFloat() < p

	private def parseFolderName(folderName: String): (Long, Int) = {
		val parts: Array[String] = folderName.split(":")
		val seed: Long = parts(0).toLong
		val n: Int = parts(1).toInt
		(seed, n)
	}

	private def loadCliquesFromFolder(folder: Path): Array[Array[Int]] = {
		val p: Path = folder.resolve("true_cliques.csv")
		val lines: Vector[String] = Files.readAllLines(p, StandardCharsets.UTF_8).asScala.toVector.drop(1)

		val byId: Map[Int, Vector[Int]] =
			lines.foldLeft(Map.empty[Int, Vector[Int]]) { (acc, line0) =>
				val line: String = line0.trim
				if (line == "") acc
				else {
					val parts: Array[String] = line.split(",", 2)
					val cid: Int = parts(0).toInt
					val node: Int = parts(1).toInt
					acc.updated(cid, acc.getOrElse(cid, Vector.empty) :+ node)
				}
			}

		byId.toVector.sortBy(_._1).map(_._2.toArray).toArray
	}

	private def writeTrueCliques(outDir: Path, cliques: Array[Array[Int]]): Unit = {
		val trueCliquesPath: Path = outDir.resolve("true_cliques.csv")
		val w = Files.newBufferedWriter(
			trueCliquesPath,
			StandardCharsets.UTF_8,
			StandardOpenOption.CREATE,
			StandardOpenOption.TRUNCATE_EXISTING,
			StandardOpenOption.WRITE
		)

		try {
			w.write("clique_id,node\n")
			cliques.indices.foreach { cid =>
				val c: Array[Int] = cliques(cid)
				c.foreach { v =>
					w.write(cid.toString)
					w.write(",")
					w.write(v.toString)
					w.write("\n")
				}
			}
		} finally {
			w.close()
		}
	}

	private def buildCliqueMembership(n: Int, cliques: Array[Array[Int]]): Array[Int] = {
		val m: Array[Int] = Array.fill(n)(-1)
		cliques.indices.foreach { idx =>
			val c: Array[Int] = cliques(idx)
			c.foreach { v =>
				require(v >= 0 && v < n)
				require(m(v) == -1)
				m(v) = idx
			}
		}
		m
	}

	private def listMultiplexFolders(inBase: Path): Vector[(String, Path, Long, Int)] = {
		if (!Files.exists(inBase)) Vector.empty
		else {
			Files
				.list(inBase)
				.iterator()
				.asScala
				.map(p => (p.getFileName.toString, p))
				.filter { case (name, p) => Files.isDirectory(p) && name.endsWith(":multiplex") }
				.map { case (name, p) =>
					val (seed, n) = parseFolderName(name)
					(name, p, seed, n)
				}
				.toVector
				.sortBy { case (_, _, seed, n) => (seed, n) }
		}
	}

	val layers: Int = 10
	val probaTruePosStr: String = "0.52"
	val probaFalsePosStr: String = "0.05"
	val proba_true_pos: Float = probaTruePosStr.toFloat
	val proba_false_pos: Float = probaFalsePosStr.toFloat

	val inBase: Path = projectRoot().resolve("test_networks")
	val outBase: Path = projectRoot().resolve("test_networks2")
	Files.createDirectories(outBase)

	val folders: Vector[(String, Path, Long, Int)] = listMultiplexFolders(inBase)
	require(folders.nonEmpty, "No multiplex folders found in test_networks")

	folders.foreach { case (inFolderName, inFolderPath, seed, n) =>
		val cliques: Array[Array[Int]] = loadCliquesFromFolder(inFolderPath)
		val cliqueMembership: Array[Int] = buildCliqueMembership(n, cliques)

		val outFolderName: String = s"${seed}:${n}:${probaTruePosStr}:${probaFalsePosStr}:multiplex"
		val outDir: Path = outBase.resolve(outFolderName)
		Files.createDirectories(outDir)

		writeTrueCliques(outDir, cliques)

		(0 until layers).foreach { layer =>
			val rng: Random = new Random(seed + layer.toLong)

			val L: SymPackedAdjacencyLayer5 = new SymPackedAdjacencyLayer5(n)
			val data: Array[Long] = L.rawData

			val fileName: String = s"${seed}:${n}:${probaTruePosStr}:${probaFalsePosStr}:${layer}"
			val outPath: Path = outDir.resolve(fileName)

			val writer = Files.newBufferedWriter(
				outPath,
				StandardCharsets.UTF_8,
				StandardOpenOption.CREATE,
				StandardOpenOption.TRUNCATE_EXISTING,
				StandardOpenOption.WRITE
			)

			try {
				writer.write("node_i,node_j\n")

				(0 until n).foreach { i =>
					var k: Long = L.rowOffset(i)
					(i + 1 until n).foreach { j =>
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
}

