sig A, B {}
sig X = A + B {
    r : A,
    s : univ -> B
}
run {} for 3 but exactly 1 A, exactly 1 B
