some sig A, B, C {}
some sig X in A + B { 
  r: some (A + B),
  s: C -> some (A + B),
  t: univ ->  some (C + A)
}

run {} for 3