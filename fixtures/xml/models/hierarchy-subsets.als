abstract sig A {}
some sig B, C extends A {}
some sig D in B + C {
	r : some A
}

run { some D&C and some D&B} for 4