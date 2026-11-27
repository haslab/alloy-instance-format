some sig A, B {}
some sig C { r : A }

fun f: univ {
	univ - r.A
}

fun g: C {
	r.A 
}

fun h: C -> A {
	r
}

fun h: C -> A -> univ {
	r -> A
}


run {} for 3