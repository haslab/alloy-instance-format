some sig A, B, C {}
some sig D {
  r: A -> some B,
  s: A -> some B -> C,
  t: A -> some B -> C -> D
}
run { } for 3