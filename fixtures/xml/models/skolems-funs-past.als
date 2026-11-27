sig A { 
  var r: set A 
}
fact {
  no r
  always r' = A -> A - r
}
fun x: set A { { a : A | once some a.r} }
run {} for exactly 2 A, 2..2 steps
