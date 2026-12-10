package pt.finances.management.benchmark;

/** How a draft field compares with the saved invoice (#22). NOT_SCORED: the saved invoice has no value to compare. */
enum FieldResult {
    RIGHT, WRONG, MISSING, NOT_SCORED
}
