sig X {
  var r : some X
}
var sig A, B {
  var r: some A,
  var s: A -> some B,
  var t: some X
}

run { always {
  A != A' and A != A'' and A' != A''
  B != B' and B != B'' and B' != B''
  X<:r != X<:r'
}} for 4 but 4 steps