error id: file://<WORKSPACE>/hello-world/src/main/scala/Main.scala:
file://<WORKSPACE>/hello-world/src/main/scala/Main.scala
empty definition using pc, found symbol in pc: 
empty definition using semanticdb
empty definition using fallback
non-local guesses:
	 -Vector#
	 -scala/Predef.Vector#
offset: 241
uri: file://<WORKSPACE>/hello-world/src/main/scala/Main.scala
text:
```scala
import math.pow
import collection.mutable.


object Main extends App {


  val layers : Int = 10

  val network_size : Int = math.pow(10,4).toInt

  val gamma : Int = 5

  val clique_num : Int = 10

  val groundTruthNetworkEmpty: mutable.Vec@@tor[(Int,Int)] = Vector.empty[(Int,Int)]

  val cliques :Array[Array[Int]]= Array(Array(1,2,3),Array(5,6),Array(8,9,10,11,12,13,14,15,16,17,18),Array(33,34,35,36,37,38,39),Array(55,56,57,58,59),Array(60,61,62,63,64,65,66),Array(70,71,72,73,74,75,76),Array(80,81,82))

  cliques.foreach(
    clique =>
      {
        clique.foreach(
          node_i => {
            clique.foreach(
              node_j => {
                if (node_i != node_j){
                  groundTruthNetworkEmpty.a
                }
              }
            )
          }
          
        )
      }
  )

  val proba_true_pos : Float= 0.60f
  val proba_false_neg :Float = 0.01f

  

}
```


#### Short summary: 

empty definition using pc, found symbol in pc: 