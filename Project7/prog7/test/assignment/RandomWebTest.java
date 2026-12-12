package assignment;

import java.io.File;
import java.io.FileWriter;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;

// Generates a random web of pages, crawls it, then checks
// random queries against a brute force answer worked out from the generated word lists

public class RandomWebTest {

    // Words are "w0" to "w39". A small vocabulary makes words repeat a lot.
    static final int VOCAB_SIZE = 40;

    static Random rnd;

    public static void main(String[] args) throws Exception {
        int pages = 300;
        int queries = 2000;
        long seed = 314;
        if (args.length > 0) {
            pages = Integer.parseInt(args[0]);
        }
        if (args.length > 1) {
            queries = Integer.parseInt(args[1]);
        }
        if (args.length > 2) {
            seed = Long.parseLong(args[2]);
        }
        rnd = new Random(seed);

        // Create a temporary directory for the generated web.
        File dir = Files.createTempDirectory("randweb_" + seed + "_").toFile();

        // content.get(p) is the list of words on page p.
        List<List<String>> content = buildWeb(dir, pages);

        // The URL the index will use for each page.
        String[] urls = new String[pages];
        for (int p = 0; p < pages; p++) {
            urls[p] = new File(dir, "p" + p + ".html").toURI().toURL().toString();
        }

        // Crawl the generated web without overwriting the main index.
        long crawlStart = System.currentTimeMillis();
        WebCrawler.Result result = WebCrawler.crawl(
                Collections.singletonList(new File(dir, "p0.html").toURI().toURL()));
        System.out.println("crawl total: " + (System.currentTimeMillis() - crawlStart) + " ms");

        // Make sure every generated page was reached.
        if (result.crawled != pages || result.failed != 0
                || result.index.pageCount() != pages) {
            throw new AssertionError("Expected to crawl " + pages
                    + " pages, but crawled " + result.crawled
                    + " with " + result.failed + " failures.");
        }

        WebIndex index = result.index;
        WebQueryEngine engine = WebQueryEngine.fromIndex(index);

        int mismatches = 0;
        long totalQueryNanos = 0;

        for (int i = 0; i < queries; i++) {
            // One to three queries side by side, which means implicit AND.
            int numParts = 1 + rnd.nextInt(3);
            List<TestQuery> parts = new ArrayList<TestQuery>();
            String queryText = "";
            for (int j = 0; j < numParts; j++) {
                TestQuery part = randomQuery(3);
                parts.add(part);
                if (j > 0) {
                    queryText = queryText + " ";
                }
                queryText = queryText + part.text();
            }

            // The correct answer, by brute force.
            Set<String> expected = new HashSet<String>();
            for (int p = 0; p < pages; p++) {
                if (matchesAll(parts, content.get(p))) {
                    expected.add(urls[p]);
                }
            }

            // The engine's answer, timed.
            long start = System.nanoTime();
            Collection<Page> results = engine.query(queryText);
            totalQueryNanos = totalQueryNanos + (System.nanoTime() - start);

            Set<String> actual = new HashSet<String>();
            for (Page page : results) {
                actual.add(page.getURL().toString());
            }

            if (!expected.equals(actual) || results.size() != actual.size()) {
                mismatches++;
                if (mismatches <= 5) {
                    System.out.println("MISMATCH for: " + queryText);
                    System.out.println("  expected " + expected.size() + ", got " + actual.size());
                }
            }
        }

        double avgMillis = totalQueryNanos / 1000000.0 / queries;
        System.out.printf("%d queries, %d mismatches, avg %.3f ms/query%n",
                queries, mismatches, avgMillis);

        // Remove the temporary web now that testing is finished.
        delete(dir);

        if (mismatches > 0) {
            System.exit(1);
        }
    }

    // Writes the pages into dir and returns the word list of each one.
    static List<List<String>> buildWeb(File dir, int pages) throws Exception {
        // Separators between words, to exercise the crawler's word splitting.
        String[] separators = { " ", ", ", "</b> ", ". ", "\n", " - " };

        List<List<String>> content = new ArrayList<List<String>>();

        for (int p = 0; p < pages; p++) {
            // Every 17th page contains no vocabulary words.
            // It must still show up in negative queries.
            int numWords = 0;
            if (p % 17 != 0) {
                numWords = 1 + rnd.nextInt(60);
            }

            List<String> words = new ArrayList<String>();
            StringBuilder html = new StringBuilder("<html><body>");

            for (int i = 0; i < numWords; i++) {
                String word = randomWord();
                words.add(word);

                // Some words are written in capitals. Search is case insensitive.
                if (rnd.nextInt(4) == 0) {
                    html.append(word.toUpperCase());
                } else {
                    html.append(word);
                }
                html.append(separators[rnd.nextInt(separators.length)]);
            }
            content.add(words);

            // Script and style text must not be indexed. These are vocabulary words,
            // so wrongly indexing them would make queries return too many pages.
            html.append("<script>w1 w2 w3 var x</script>");
            html.append("<style>w4 {}</style>");

            // A link to the next page (with a fragment) keeps the whole web reachable.
            html.append("<a href='p").append((p + 1) % pages).append(".html#frag'>next</a>");
            words.add("next");

            // Three random links, with the tag and attribute in capitals.
            for (int k = 0; k < 3; k++) {
                html.append("<A HREF=\"p").append(rnd.nextInt(pages)).append(".html\">l</A>");
                words.add("l");
            }
            html.append("</body></html>");

            writeFile(new File(dir, "p" + p + ".html"), html.toString());
        }
        return content;
    }

    // Deletes the generated web after testing is finished.
    static void delete(File file) {
        File[] children = file.listFiles();
        if (children != null) {
            for (File child : children) {
                delete(child);
            }
        }
        file.delete();
    }

    static void writeFile(File file, String text) throws Exception {
        FileWriter out = new FileWriter(file);
        out.write(text);
        out.close();
    }

    static String randomWord() {
        return "w" + rnd.nextInt(VOCAB_SIZE);
    }

    static final int WORD = 0;      // w5
    static final int NOT_WORD = 1;  // !w5
    static final int PHRASE = 2;    // "w5 w6 w7"
    static final int AND = 3;       // ( query & query )
    static final int OR = 4;        // ( query | query )
    static final int NOT_QUERY = 5; // !query, so !( query | query ) is covered too

    // A random query that can write itself as search text and check, by brute force,
    // whether a page (a list of words) matches it.

    static class TestQuery {
        int kind;
        String word;          // WORD and NOT_WORD, lowercase
        String shownWord;     // WORD: same word, maybe in capitals
        List<String> phrase;  // PHRASE
        TestQuery left;       // AND and OR
        TestQuery right;      // AND and OR
        TestQuery inner;      // NOT_QUERY

        String text() {
            if (kind == WORD) {
                return shownWord;
            }
            if (kind == NOT_WORD) {
                return "!" + word;
            }
            if (kind == PHRASE) {
                String result = "\"";
                for (int i = 0; i < phrase.size(); i++) {
                    if (i > 0) {
                        result = result + " ";
                    }
                    result = result + phrase.get(i);
                }
                return result + "\"";
            }
            if (kind == NOT_QUERY) {
                return "!" + inner.text();
            }
            if (kind == AND) {
                return "(" + left.text() + " & " + right.text() + ")";
            }
            return "(" + left.text() + " | " + right.text() + ")";
        }

        boolean matches(List<String> page) {
            if (kind == WORD) {
                return page.contains(word);
            }
            if (kind == NOT_WORD) {
                return !page.contains(word);
            }
            if (kind == PHRASE) {
                return hasPhrase(page, phrase);
            }
            if (kind == NOT_QUERY) {
                return !inner.matches(page);
            }
            if (kind == AND) {
                return left.matches(page) && right.matches(page);
            }
            return left.matches(page) || right.matches(page);
        }
    }

    // Makes a random query. AND/OR/NOT_QUERY nest at most depth levels deep.
    static TestQuery randomQuery(int depth) {
        int pick;
        if (depth <= 0) {
            pick = rnd.nextInt(4);   // simple queries only
        } else {
            pick = rnd.nextInt(7);   // 4 and 5 mean AND/OR, 6 means NOT_QUERY
        }

        TestQuery q = new TestQuery();

        if (pick == 0 || pick == 1) {
            q.kind = WORD;
            q.word = randomWord();
            if (rnd.nextBoolean()) {
                q.shownWord = q.word.toUpperCase();
            } else {
                q.shownWord = q.word;
            }
        } else if (pick == 2) {
            q.kind = NOT_WORD;
            q.word = randomWord();
        } else if (pick == 3) {
            q.kind = PHRASE;
            q.phrase = new ArrayList<String>();
            int length = 2 + rnd.nextInt(2);
            for (int i = 0; i < length; i++) {
                q.phrase.add(randomWord());
            }
        } else if (pick == 6) {
            q.kind = NOT_QUERY;
            q.inner = randomQuery(depth - 1);
        } else {
            q.left = randomQuery(depth - 1);
            q.right = randomQuery(depth - 1);
            if (rnd.nextBoolean()) {
                q.kind = AND;
            } else {
                q.kind = OR;
            }
        }
        return q;
    }

    static boolean matchesAll(List<TestQuery> parts, List<String> page) {
        for (TestQuery part : parts) {
            if (!part.matches(page)) {
                return false;
            }
        }
        return true;
    }

    // Whether the phrase appears in the page as consecutive words.
    static boolean hasPhrase(List<String> page, List<String> phrase) {
        for (int start = 0; start + phrase.size() <= page.size(); start++) {
            boolean allMatch = true;
            for (int j = 0; j < phrase.size(); j++) {
                if (!page.get(start + j).equals(phrase.get(j))) {
                    allMatch = false;
                    break;
                }
            }
            if (allMatch) {
                return true;
            }
        }
        return false;
    }
}
