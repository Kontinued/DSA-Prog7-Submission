import assignment.BoggleDictionary;
import assignment.BoggleGame;
import assignment.GameDictionary;
import assignment.GameManager;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.awt.Point;
import java.io.File;
import java.io.FileWriter;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class BogglePeerReviewTest {
    private static File dictionaryFile;
    private static final char[][] BOARD = {
            {'E', 'E', 'C', 'A'},
            {'A', 'L', 'E', 'P'},
            {'H', 'N', 'B', 'O'},
            {'Q', 'T', 'T', 'Y'}
    };

    private BoggleDictionary dictionary;
    private GameManager game;

    @BeforeAll
    static void setupAll() throws IOException {
        dictionaryFile = File.createTempFile("boggle_test_dict", ".txt");
        dictionaryFile.deleteOnExit();

        FileWriter writer = new FileWriter(dictionaryFile);
        writer.write("bent\ncat\nclan\nclean\nlean\nlent\n");
        writer.write("pace\npeace\npeel\npent\nplace\npope\n");
        writer.close();
    }

    @BeforeEach
    void setupEach() throws IOException {
        dictionary = new GameDictionary();
        dictionary.loadDictionary(dictionaryFile.getAbsolutePath());

        game = new GameManager();
        game.newGame(4, 1, "cubes.txt", dictionary);
        game.setGame(BOARD);
    }

    @Test
    void dictionarySupportsWordsPrefixesAndIteration() {
        assertTrue(dictionary.contains("peace"));
        assertTrue(dictionary.contains("PEACE"));
        assertFalse(dictionary.contains("pea"));
        assertTrue(dictionary.isPrefix("PEA"));
        assertFalse(dictionary.isPrefix("peaces"));

        Set<String> wordsFound = new HashSet<>();
        for (String word : dictionary) {
            wordsFound.add(word.toLowerCase());
        }

        Set<String> expectedWords = new HashSet<>(Arrays.asList(
                "bent", "cat", "clan", "clean", "lean", "lent",
                "pace", "peace", "peel", "pent", "place", "pope"));
        assertEquals(expectedWords, wordsFound);
    }

    @Test
    void validWordScoresAndReturnsPathInWordOrder() {
        assertEquals(2, game.addWord("PEACE", 0));
        assertEquals(2, game.getScores()[0]);

        List<Point> path = game.getLastAddedWord();
        assertNotNull(path);
        assertEquals("peace".length(), path.size());

        for (int i = 0; i < path.size(); i++) {
            Point point = path.get(i);
            assertEquals(Character.toLowerCase("peace".charAt(i)),
                    Character.toLowerCase(BOARD[point.y][point.x]));
        }
    }

    @Test
    void invalidShortOffBoardAndRepeatedWordsDoNotScore() {
        assertEquals(2, game.addWord("peace", 0));
        List<Point> acceptedPath = new ArrayList<>(game.getLastAddedWord());

        assertEquals(0, game.addWord("peace", 0));
        assertEquals(0, game.addWord("cat", 0));
        assertEquals(0, game.addWord("place", 0));
        assertEquals(2, game.getScores()[0]);
        assertEquals(acceptedPath, game.getLastAddedWord());
    }

    @Test
    void bothSearchTacticsFindWordsAndExcludeClaimedWords() {
        Set<String> expectedWords = new HashSet<>(Arrays.asList(
                "bent", "clan", "clean", "lean", "lent", "pace", "peace", "peel", "pent"));

        game.setSearchTactic(BoggleGame.SearchTactic.SEARCH_BOARD);
        Set<String> boardWords = new HashSet<>();
        for (String word : game.getAllWords()) {
            boardWords.add(word.toLowerCase());
        }
        assertEquals(expectedWords, boardWords);

        game.setSearchTactic(BoggleGame.SearchTactic.SEARCH_DICT);
        Set<String> dictionaryWords = new HashSet<>();
        for (String word : game.getAllWords()) {
            dictionaryWords.add(word.toLowerCase());
        }
        assertEquals(expectedWords, dictionaryWords);

        assertEquals(1, game.addWord("pace", 0));
        Collection<String> remainingWords = game.getAllWords();
        assertFalse(remainingWords.contains("pace"));
        assertEquals(expectedWords.size() - 1, remainingWords.size());
    }

    @Test
    void lastAddedWordIsNullBeforeAnyWordHasBeenAccepted() {
        assertNull(game.getLastAddedWord());
    }

    @Test
    void addingWordForAnotherPlayerUsesThatPlayersScore() throws IOException {
        game.newGame(4, 2, "cubes.txt", dictionary);
        game.setGame(BOARD);

        assertEquals(1, game.addWord("bent", 1));
        assertEquals(0, game.getScores()[0]);
        assertEquals(1, game.getScores()[1]);
    }

    @Test
    void resettingBoardClearsScoresAndPreviousPath() {
        assertEquals(2, game.addWord("peace", 0));
        assertNotNull(game.getLastAddedWord());

        game.setGame(BOARD);

        assertEquals(0, game.getScores()[0]);
        assertNull(game.getLastAddedWord());
    }
}
