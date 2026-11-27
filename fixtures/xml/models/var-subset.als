sig X, Y {
  var x: some X
}
var sig A in X+Y {
  var r: some A,
  var s: A -> some Y,
  var t: some X
}

run { always {
  A != A' and A != A'' and A' != A''
  X<:x != X<:x'
}} for 4 but 4 steps