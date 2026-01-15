file://<WORKSPACE>/hello-world/src/main/scala/Main.scala
### java.lang.IllegalArgumentException: requirement failed: 
  Incompatible args to makeBinop: !isExpr but targs=List(<empty>)
     while compiling: file://<WORKSPACE>/hello-world/src/main/scala/Main.scala
        during phase: globalPhase=<no phase>, enteringPhase=parser
     library version: version 2.13.12
    compiler version: version 2.13.12
  reconstructed args: -classpath <WORKSPACE>/hello-world/.bloop/hello-world/bloop-bsp-clients-classes/classes-Metals-WdivH2atS-WK4BC209Q1ow==:<HOME>/.cache/bloop/semanticdb/com.sourcegraph.semanticdb-javac.0.11.1/semanticdb-javac-0.11.1.jar:<HOME>/.cache/coursier/v1/https/repo1.maven.org/maven2/org/scala-lang/scala-library/2.13.12/scala-library-2.13.12.jar:<HOME>/.cache/coursier/v1/https/repo1.maven.org/maven2/org/scala-lang/modules/scala-parser-combinators_2.13/2.3.0/scala-parser-combinators_2.13-2.3.0.jar -Xplugin-require:semanticdb -Yrangepos -Ymacro-expand:discard -Ycache-plugin-class-loader:last-modified -Ypresentation-any-thread

  last tree to typer: EmptyTree
       tree position: <unknown>
            tree tpe: <notype>
              symbol: null
           call site: <none> in <none>

== Source file context for tree position ==



occurred in the presentation compiler.

presentation compiler configuration:
Scala version: 2.13.12
Classpath:
<WORKSPACE>/hello-world/.bloop/hello-world/bloop-bsp-clients-classes/classes-Metals-WdivH2atS-WK4BC209Q1ow== [exists ], <HOME>/.cache/bloop/semanticdb/com.sourcegraph.semanticdb-javac.0.11.1/semanticdb-javac-0.11.1.jar [exists ], <HOME>/.cache/coursier/v1/https/repo1.maven.org/maven2/org/scala-lang/scala-library/2.13.12/scala-library-2.13.12.jar [exists ], <HOME>/.cache/coursier/v1/https/repo1.maven.org/maven2/org/scala-lang/modules/scala-parser-combinators_2.13/2.3.0/scala-parser-combinators_2.13-2.3.0.jar [exists ]
Options:
-Yrangepos -Xplugin-require:semanticdb


action parameters:
offset: 1332
uri: file://<WORKSPACE>/hello-world/src/main/scala/Main.scala
text:
```scala
import math.pow
import scala.util.Random


object Main extends App {
  import scala.util.Random

  def sampleSignal(rng: Random, p: Float): Float = {
    if (rng.nextFloat() < p) 0.5f + rng.nextFloat() * 0.5f
    else rng.nextFloat() * 0.49f
  }



  val layers : Int = 10

  val network_size : Int = math.pow(10,6).toInt

  val gamma : Int = 5

  val clique_num : Int = 10

  var groundTruthNetworkEmpty: Vector[(Int,Int)] = Vector.empty[(Int,Int)]

  val cliques :Array[Array[Int]]= Array(Array(1,2,3),Array(5,6),Array(8,9,10,11,12,13,14,15,16,17,18),Array(33,34,35,36,37,38,39),Array(55,56,57,58,59),Array(60,61,62,63,64,65,66),Array(70,71,72,73,74,75,76),Array(80,81,82))

  cliques.foreach(
    clique =>
      {
        clique.foreach(
          node_i => {
            clique.foreach(
              node_j => {
                if (node_i != node_j){
                  groundTruthNetworkEmpty.appended((node_j,node_i))
                }
              }
            )
          }
          
        )
      }
  )

  val nodes: Vector[Int] =
    cliques.iterator
      .flatten
      .toSet
      .toVector
      .sorted

  val proba_true_pos : Float= 0.60f
  val proba_false_neg :Float = 0.01f

  var layerEdgeList : Vector[Vector[(Int,Int)]] = Vector.empty[Vector[Int,Int]]

  for (i<- 1 to layers) {
    var edgelist Vector[(@@)]= Vector[(Int,Int)]
    layerEdgeList.appended(edgelist)
    for (i<- 1 to network_size) {
      for (i<-1 to network_size) {
        cliques.foreach(
          clique => {
            clique.foreach(
              node_i => {
                edgelist.append
              }
            )
          }
        )
      }
    }
  }

}
```



#### Error stacktrace:

```
scala.reflect.internal.SymbolTable.throwRequirementError(SymbolTable.scala:173)
	scala.tools.nsc.ast.parser.Parsers$Parser.makeBinop(Parsers.scala:938)
	scala.tools.nsc.ast.parser.Parsers$Parser.finishBinaryOp(Parsers.scala:1042)
	scala.tools.nsc.ast.parser.Parsers$Parser.loop$1(Parsers.scala:1071)
	scala.tools.nsc.ast.parser.Parsers$Parser.reduceStack(Parsers.scala:1074)
	scala.tools.nsc.ast.parser.Parsers$Parser.reduceStack(Parsers.scala:1052)
	scala.tools.nsc.ast.parser.Parsers$Parser.reducePatternStack(Parsers.scala:1046)
	scala.tools.nsc.ast.parser.Parsers$Parser$SeqContextSensitive.loop$6(Parsers.scala:2259)
	scala.tools.nsc.ast.parser.Parsers$Parser$SeqContextSensitive.$anonfun$pattern3$4(Parsers.scala:2263)
	scala.reflect.internal.Trees$TreeContextApiImpl.orElse(Trees.scala:111)
	scala.tools.nsc.ast.parser.Parsers$Parser$SeqContextSensitive.pattern3(Parsers.scala:2263)
	scala.tools.nsc.ast.parser.Parsers$Parser$SeqContextSensitive.pattern2(Parsers.scala:2215)
	scala.tools.nsc.ast.parser.Parsers$Parser.$anonfun$patDefOrDcl$1(Parsers.scala:2897)
	scala.tools.nsc.ast.parser.Parsers$Parser.patDefOrDcl(Parsers.scala:868)
	scala.tools.nsc.ast.parser.Parsers$Parser.defOrDcl(Parsers.scala:2870)
	scala.tools.nsc.ast.parser.Parsers$Parser.localDef(Parsers.scala:3543)
	scala.tools.nsc.ast.parser.Parsers$Parser.$anonfun$blockStatSeq$1(Parsers.scala:3575)
	scala.tools.nsc.ast.parser.Parsers$Parser.checkNoEscapingPlaceholders(Parsers.scala:498)
	scala.tools.nsc.ast.parser.Parsers$Parser.blockStatSeq(Parsers.scala:3561)
	scala.tools.nsc.ast.parser.Parsers$Parser.block(Parsers.scala:2032)
	scala.tools.nsc.ast.parser.Parsers$Parser.$anonfun$blockExpr$1(Parsers.scala:2019)
	scala.tools.nsc.ast.parser.ParsersCommon$ParserCommon.inBraces(Parsers.scala:66)
	scala.tools.nsc.ast.parser.Parsers$Parser.blockExpr(Parsers.scala:2018)
	scala.tools.nsc.ast.parser.Parsers$Parser.simpleExpr(Parsers.scala:1929)
	scala.tools.nsc.ast.parser.Parsers$Parser.prefixExpr(Parsers.scala:1896)
	scala.tools.nsc.ast.parser.Parsers$Parser.postfixExpr(Parsers.scala:1869)
	scala.tools.nsc.ast.parser.Parsers$Parser.parseOther$1(Parsers.scala:1764)
	scala.tools.nsc.ast.parser.Parsers$Parser.expr0(Parsers.scala:1820)
	scala.tools.nsc.ast.parser.Parsers$Parser.expr(Parsers.scala:1666)
	scala.tools.nsc.ast.parser.Parsers$Parser.expr(Parsers.scala:1664)
	scala.tools.nsc.ast.parser.Parsers$Parser.parseFor$1(Parsers.scala:1740)
	scala.tools.nsc.ast.parser.Parsers$Parser.expr0(Parsers.scala:1747)
	scala.tools.nsc.ast.parser.Parsers$Parser.expr(Parsers.scala:1666)
	scala.tools.nsc.ast.parser.Parsers$Parser.statement(Parsers.scala:1639)
	scala.tools.nsc.ast.parser.Parsers$Parser$$anonfun$templateStat$1.applyOrElse(Parsers.scala:3492)
	scala.tools.nsc.ast.parser.Parsers$Parser$$anonfun$templateStat$1.applyOrElse(Parsers.scala:3484)
	scala.tools.nsc.ast.parser.Parsers$Parser.statSeq(Parsers.scala:3416)
	scala.tools.nsc.ast.parser.Parsers$Parser.$anonfun$templateStats$1(Parsers.scala:3483)
	scala.tools.nsc.ast.parser.Parsers$Parser.checkNoEscapingPlaceholders(Parsers.scala:498)
	scala.tools.nsc.ast.parser.Parsers$Parser.templateStats(Parsers.scala:3483)
	scala.tools.nsc.ast.parser.Parsers$Parser.templateStatSeq(Parsers.scala:3470)
	scala.tools.nsc.ast.parser.Parsers$Parser.templateBody(Parsers.scala:3375)
	scala.tools.nsc.ast.parser.Parsers$Parser.templateBodyOpt(Parsers.scala:3382)
	scala.tools.nsc.ast.parser.Parsers$Parser.template(Parsers.scala:3302)
	scala.tools.nsc.ast.parser.Parsers$Parser.templateOpt(Parsers.scala:3339)
	scala.tools.nsc.ast.parser.Parsers$Parser.objectDef(Parsers.scala:3224)
	scala.tools.nsc.ast.parser.Parsers$Parser.tmplDef(Parsers.scala:3158)
	scala.tools.nsc.ast.parser.Parsers$Parser.topLevelTmplDef(Parsers.scala:3139)
	scala.tools.nsc.ast.parser.Parsers$Parser$$anonfun$topStat$1.$anonfun$applyOrElse$1(Parsers.scala:3439)
	scala.tools.nsc.ast.parser.Parsers$Parser.joinComment(Parsers.scala:799)
	scala.tools.nsc.ast.parser.Parsers$Parser$$anonfun$topStat$1.applyOrElse(Parsers.scala:3439)
	scala.tools.nsc.ast.parser.Parsers$Parser$$anonfun$topStat$1.applyOrElse(Parsers.scala:3432)
	scala.tools.nsc.ast.parser.Parsers$Parser.statSeq(Parsers.scala:3416)
	scala.tools.nsc.ast.parser.Parsers$Parser.topStatSeq(Parsers.scala:3431)
	scala.tools.nsc.ast.parser.Parsers$Parser.topstats$1(Parsers.scala:3628)
	scala.tools.nsc.ast.parser.Parsers$Parser.$anonfun$compilationUnit$1(Parsers.scala:3634)
	scala.tools.nsc.ast.parser.Parsers$Parser.checkNoEscapingPlaceholders(Parsers.scala:498)
	scala.tools.nsc.ast.parser.Parsers$Parser.compilationUnit(Parsers.scala:3598)
	scala.tools.nsc.ast.parser.Parsers$SourceFileParser.$anonfun$parseStartRule$1(Parsers.scala:168)
	scala.tools.nsc.ast.parser.Parsers$Parser.$anonfun$parse$1(Parsers.scala:368)
	scala.tools.nsc.ast.parser.Parsers$Parser.parseRule(Parsers.scala:361)
	scala.tools.nsc.ast.parser.Parsers$Parser.parse(Parsers.scala:368)
	scala.tools.nsc.ast.parser.Parsers$UnitParser.$anonfun$smartParse$1(Parsers.scala:265)
	scala.tools.nsc.ast.parser.Parsers$UnitParser.smartParse(Parsers.scala:240)
	scala.tools.nsc.ast.parser.SyntaxAnalyzer.scala$tools$nsc$ast$parser$SyntaxAnalyzer$$initialUnitBody(SyntaxAnalyzer.scala:94)
	scala.tools.nsc.ast.parser.SyntaxAnalyzer$ParserPhase.apply(SyntaxAnalyzer.scala:106)
	scala.tools.nsc.Global$GlobalPhase.applyPhase(Global.scala:480)
	scala.tools.nsc.Global$Run.$anonfun$compileLate$2(Global.scala:1685)
	scala.tools.nsc.Global$Run.$anonfun$compileLate$2$adapted(Global.scala:1684)
	scala.collection.IterableOnceOps.foreach(IterableOnce.scala:576)
	scala.collection.IterableOnceOps.foreach$(IterableOnce.scala:574)
	scala.collection.AbstractIterator.foreach(Iterator.scala:1300)
	scala.tools.nsc.Global$Run.compileLate(Global.scala:1684)
	scala.tools.nsc.interactive.Global.parseAndEnter(Global.scala:668)
	scala.tools.nsc.interactive.Global.typeCheck(Global.scala:678)
	scala.meta.internal.pc.Compat.$anonfun$runOutline$1(Compat.scala:57)
	scala.collection.IterableOnceOps.foreach(IterableOnce.scala:576)
	scala.collection.IterableOnceOps.foreach$(IterableOnce.scala:574)
	scala.collection.AbstractIterable.foreach(Iterable.scala:933)
	scala.meta.internal.pc.Compat.runOutline(Compat.scala:49)
	scala.meta.internal.pc.Compat.runOutline(Compat.scala:35)
	scala.meta.internal.pc.Compat.runOutline$(Compat.scala:33)
	scala.meta.internal.pc.MetalsGlobal.runOutline(MetalsGlobal.scala:36)
	scala.meta.internal.pc.ScalaCompilerWrapper.compiler(ScalaCompilerAccess.scala:19)
	scala.meta.internal.pc.ScalaCompilerWrapper.compiler(ScalaCompilerAccess.scala:14)
	scala.meta.internal.pc.ScalaPresentationCompiler.$anonfun$signatureHelp$1(ScalaPresentationCompiler.scala:416)
```
#### Short summary: 

java.lang.IllegalArgumentException: requirement failed: 
  Incompatible args to makeBinop: !isExpr but targs=List(<empty>)
     while compiling: file://<WORKSPACE>/hello-world/src/main/scala/Main.scala
        during phase: globalPhase=<no phase>, enteringPhase=parser
     library version: version 2.13.12
    compiler version: version 2.13.12
  reconstructed args: -classpath <WORKSPACE>/hello-world/.bloop/hello-world/bloop-bsp-clients-classes/classes-Metals-WdivH2atS-WK4BC209Q1ow==:<HOME>/.cache/bloop/semanticdb/com.sourcegraph.semanticdb-javac.0.11.1/semanticdb-javac-0.11.1.jar:<HOME>/.cache/coursier/v1/https/repo1.maven.org/maven2/org/scala-lang/scala-library/2.13.12/scala-library-2.13.12.jar:<HOME>/.cache/coursier/v1/https/repo1.maven.org/maven2/org/scala-lang/modules/scala-parser-combinators_2.13/2.3.0/scala-parser-combinators_2.13-2.3.0.jar -Xplugin-require:semanticdb -Yrangepos -Ymacro-expand:discard -Ycache-plugin-class-loader:last-modified -Ypresentation-any-thread

  last tree to typer: EmptyTree
       tree position: <unknown>
            tree tpe: <notype>
              symbol: null
           call site: <none> in <none>

== Source file context for tree position ==

