sig X {}
sig Y {
  r: seq X,
  s: seq X -> Y
}

run { 
	all disj y1,y2:Y | inds[y1.r] != inds[y2.r] and ((y1.s).Y).X != ((y2.s).Y).X
} for 3 but exactly 3 Y, 4 seq
