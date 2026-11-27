enum Color { Red, Green, Blue }
sig Item { color: some Color }
run { all disj i1,i2: Item | i1.color != i2.color } for exactly 4 Item
