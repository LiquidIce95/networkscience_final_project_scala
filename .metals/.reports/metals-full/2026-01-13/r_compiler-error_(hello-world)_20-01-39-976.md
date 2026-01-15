file://<WORKSPACE>/hello-world/src/main/scala/Main.scala
### scala.reflect.internal.FatalError: 
  ThisType(value $anonfun) for sym which is not a class
     while compiling: file://<WORKSPACE>/hello-world/src/main/scala/Main.scala
        during phase: globalPhase=<no phase>, enteringPhase=parser
     library version: version 2.13.12
    compiler version: version 2.13.12
  reconstructed args: -classpath <WORKSPACE>/hello-world/.bloop/hello-world/bloop-bsp-clients-classes/classes-Metals-WdivH2atS-WK4BC209Q1ow==:<HOME>/.cache/bloop/semanticdb/com.sourcegraph.semanticdb-javac.0.11.1/semanticdb-javac-0.11.1.jar:<HOME>/.cache/coursier/v1/https/repo1.maven.org/maven2/org/scala-lang/scala-library/2.13.12/scala-library-2.13.12.jar:<HOME>/.cache/coursier/v1/https/repo1.maven.org/maven2/org/scala-lang/modules/scala-parser-combinators_2.13/2.3.0/scala-parser-combinators_2.13-2.3.0.jar -Xplugin-require:semanticdb -Yrangepos -Ymacro-expand:discard -Ycache-plugin-class-loader:last-modified -Ypresentation-any-thread

  last tree to typer: Ident(x$1)
       tree position: line 57 of file://<WORKSPACE>/hello-world/src/main/scala/Main.scala
            tree tpe: Vector[Vector[(Int, Int, Float)]]
              symbol: value layerEdgeList_=
   symbol definition: x$1: Vector[Vector[(Int, Int, Float)]] (a TermSymbol)
      symbol package: <empty>
       symbol owners: value layerEdgeList_= -> variable layerEdgeList -> object Main
           call site: <none> in <none>

== Source file context for tree position ==

    54   val proba_true_pos : Float= 0.60f
    55   val proba_false_neg :Float = 0.01f
    56 
    57   var layerEdgeList : Vector[Vector[(Int,Int,Float)]] = Vector.empty[Vector[(Int,Int,Float)]]
    58 
    59   for (i<- 1 to layers) {
    60     var edgelist : Vector[(Int,Int,Float)]= Vector.empty[(Int,Int,Float)]

occurred in the presentation compiler.

presentation compiler configuration:
Scala version: 2.13.12
Classpath:
<WORKSPACE>/hello-world/.bloop/hello-world/bloop-bsp-clients-classes/classes-Metals-WdivH2atS-WK4BC209Q1ow== [exists ], <HOME>/.cache/bloop/semanticdb/com.sourcegraph.semanticdb-javac.0.11.1/semanticdb-javac-0.11.1.jar [exists ], <HOME>/.cache/coursier/v1/https/repo1.maven.org/maven2/org/scala-lang/scala-library/2.13.12/scala-library-2.13.12.jar [exists ], <HOME>/.cache/coursier/v1/https/repo1.maven.org/maven2/org/scala-lang/modules/scala-parser-combinators_2.13/2.3.0/scala-parser-combinators_2.13-2.3.0.jar [exists ]
Options:
-Yrangepos -Xplugin-require:semanticdb


action parameters:
offset: 1907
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

  val rng: Random = new Random(1337L)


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

  var layerEdgeList : Vector[Vector[(Int,Int,Float)]] = Vector.empty[Vector[(Int,Int,Float)]]

  for (i<- 1 to layers) {
    var edgelist : Vector[(Int,Int,Float)]= Vector.empty[(Int,Int,Float)]
    layerEdgeList.appended(edgelist)
    cliques.foreach(
          clique => {
            clique.foreach(
              node_i => {
                clique.foreach(
                  node_j => {
                    edgelist.appended((node_i,node_j,sampleSignal(rng,proba_true_pos)))
                  }
                )
              }
            )
          }
        )
    }
    edgelist.
    for (i<- 1 to network_size) {
      for (j<-1 to network_size) {
        if@@ (i!=nodes(i-1) && j!=nodes(j-1)){
          e
        }
    }
  }

}
```



#### Error stacktrace:

```
scala.reflect.internal.Reporting.abort(Reporting.scala:70)
	scala.reflect.internal.Reporting.abort$(Reporting.scala:66)
	scala.reflect.internal.SymbolTable.abort(SymbolTable.scala:28)
	scala.reflect.internal.Types$ThisType.<init>(Types.scala:1394)
	scala.reflect.internal.Types$UniqueThisType.<init>(Types.scala:1414)
	scala.reflect.internal.Types$ThisType$.apply(Types.scala:1418)
	scala.meta.internal.pc.AutoImportsProvider$$anonfun$autoImports$3.applyOrElse(AutoImportsProvider.scala:75)
	scala.meta.internal.pc.AutoImportsProvider$$anonfun$autoImports$3.applyOrElse(AutoImportsProvider.scala:60)
	scala.collection.immutable.List.collect(List.scala:267)
	scala.meta.internal.pc.AutoImportsProvider.autoImports(AutoImportsProvider.scala:60)
	scala.meta.internal.pc.ScalaPresentationCompiler.$anonfun$autoImports$1(ScalaPresentationCompiler.scala:384)
```
#### Short summary: 

scala.reflect.internal.FatalError: 
  ThisType(value $anonfun) for sym which is not a class
     while compiling: file://<WORKSPACE>/hello-world/src/main/scala/Main.scala
        during phase: globalPhase=<no phase>, enteringPhase=parser
     library version: version 2.13.12
    compiler version: version 2.13.12
  reconstructed args: -classpath <WORKSPACE>/hello-world/.bloop/hello-world/bloop-bsp-clients-classes/classes-Metals-WdivH2atS-WK4BC209Q1ow==:<HOME>/.cache/bloop/semanticdb/com.sourcegraph.semanticdb-javac.0.11.1/semanticdb-javac-0.11.1.jar:<HOME>/.cache/coursier/v1/https/repo1.maven.org/maven2/org/scala-lang/scala-library/2.13.12/scala-library-2.13.12.jar:<HOME>/.cache/coursier/v1/https/repo1.maven.org/maven2/org/scala-lang/modules/scala-parser-combinators_2.13/2.3.0/scala-parser-combinators_2.13-2.3.0.jar -Xplugin-require:semanticdb -Yrangepos -Ymacro-expand:discard -Ycache-plugin-class-loader:last-modified -Ypresentation-any-thread

  last tree to typer: Ident(x$1)
       tree position: line 57 of file://<WORKSPACE>/hello-world/src/main/scala/Main.scala
            tree tpe: Vector[Vector[(Int, Int, Float)]]
              symbol: value layerEdgeList_=
   symbol definition: x$1: Vector[Vector[(Int, Int, Float)]] (a TermSymbol)
      symbol package: <empty>
       symbol owners: value layerEdgeList_= -> variable layerEdgeList -> object Main
           call site: <none> in <none>

== Source file context for tree position ==

    54   val proba_true_pos : Float= 0.60f
    55   val proba_false_neg :Float = 0.01f
    56 
    57   var layerEdgeList : Vector[Vector[(Int,Int,Float)]] = Vector.empty[Vector[(Int,Int,Float)]]
    58 
    59   for (i<- 1 to layers) {
    60     var edgelist : Vector[(Int,Int,Float)]= Vector.empty[(Int,Int,Float)]