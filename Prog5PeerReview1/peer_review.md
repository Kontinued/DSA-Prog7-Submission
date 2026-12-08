# Project 5 Peer Review

## Testing methodology

Tested the submitted `Boggle.jar` through its public `BoggleDictionary` and
`BoggleGame` interfaces using the JAR's JUnit runner. The tests use the fixed
4-by-4 board from the assignment example and a small, sorted dictionary
containing both board words and valid words that are not on the board. They
check dictionary lookup and iteration, scoring, duplicate and invalid
submissions, returned word paths, both computer-search tactics, per-player
scores, and board-reset behavior.

Test code: [`BogglePeerReviewTest.java`](./test/BogglePeerReviewTest.java)

## Summary of findings

The dictionary operations, search results, and basic scoring behaved as
expected in the controlled tests. Two issues were found in
`getLastAddedWord()`: its `Point` coordinates do not match the conventional
column/row interpretation needed to index a row-major board, and its
null/previous-path behavior does not match the interface contract.

## Detailed comments

1. **Returned word path uses reversed coordinates.** Adding `peace` to the
   assignment example board succeeds for 2 points, but the returned path
   cannot be used as `board[point.y][point.x]`: its first point resolves to
   `T`, not `P`. The path appears to store row in `Point.x` and column in
   `Point.y`. A caller highlighting the path using the usual x=column,
   y=row convention will mark the wrong cells. See
   `validWordScoresAndReturnsPathInWordOrder()` in the test code.

2. **Last-path lifecycle violates the interface contract.** Before any
   successful word is added, and after `setGame` resets the board,
   `getLastAddedWord()` returns an empty list rather than `null`. Also, after
   successfully adding `peace`, a rejected duplicate submission causes the
   previously successful path to become empty. The interface specifies
   `null` when no word has been successfully added and describes the return
   value as the previous successfully added word. See
   `lastAddedWordIsNullBeforeAnyWordHasBeenAccepted()`,
   `invalidShortOffBoardAndRepeatedWordsDoNotScore()`, and
   `resettingBoardClearsScoresAndPreviousPath()`.

The JAR test run found 7 tests: 3 passed and 4 failed. The failures are the
coordinate mismatch and the last-path lifecycle cases described above.
