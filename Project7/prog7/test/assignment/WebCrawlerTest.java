package assignment;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

import java.io.File;
import java.net.URL;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.Set;
import java.util.TreeSet;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

// Tests for the crawler, the index and the query engine.
// Everything runs on a small web of HTML files written to a temp directory, so
// nothing here touches index.db. RandomWebTest checks the query engine against a
// brute force answer on random webs. These tests cover the cases it cannot reach.
//
// The test web, and what each page holds:
//   index.html  title "Home Page". hoojiedoober, cats, dogs, <b>foo</b>bar. A script
//               and a style full of words that must NOT be indexed. Links to a.html
//               (twice, with fragments), sub/b.html, empty.html, missing.html (it does
//               not exist), pic.png and a mailto link.
//   a.html      title "Page A". john paul george and ringo, don't, VIC-20. Links back
//               to index.html, which makes a cycle.
//   sub/b.html  john paul ringo george, cats, only. A relative link to ../index.html.
//   empty.html  no text at all.
//   orphan.html nothing links to it, so the crawl must never reach it.
public class WebCrawlerTest {
    private static File dir;
    private static WebCrawler.Result crawl;
    private WebQueryEngine engine;

    private static void write(String name, String html) throws Exception {
        File file = new File(dir, name);
        file.getParentFile().mkdirs();
        Files.write(file.toPath(), html.getBytes("UTF-8"));
    }

    @BeforeAll
    public static void setupAll() throws Exception {
        dir = Files.createTempDirectory("webcrawlertest").toFile();
        write("index.html", "<html><head><title>Home Page</title>"
            + "<style>.x { background: red; }</style></head><body>"
            + "<h1>Welcome to HoojieDoober land</h1><p>Cats and dogs. <b>foo</b>bar</p>"
            + "<A HREF=\"a.html#top\">A</A> <a href=\"a.html#bottom\">A</a> "
            + "<a href=\"sub/b.html\">B</a> <a href=\"empty.html\">E</a> "
            + "<a href=\"missing.html\">x</a> <a href=\"pic.png\">p</a> "
            + "<a href=\"mailto:x@y.com\">m</a>"
            + "<script>function secretscriptword() {}</script></body></html>");
        write("a.html", "<html><head><title>Page A</title></head><body>"
            + "John Paul George and Ringo. Don't stop. VIC-20 rocks. "
            + "<a href=\"index.html\">home</a></body></html>");
        write("sub/b.html", "<html><body><p>john paul ringo george</p><p>cats only</p>"
            + "<a href=\"../index.html\">up</a></body></html>");
        write("empty.html", "<html><body></body></html>");
        write("orphan.html", "<html><body>orphanword</body></html>");
        crawl = WebCrawler.crawl(Collections.singletonList(new File(dir, "index.html").toURI().toURL()));
    }

    @AfterAll
    public static void teardownAll() {
        delete(dir);
    }

    private static void delete(File file) {
        File[] children = file.listFiles();
        if (children != null) {
            for (File child : children) {
                delete(child);
            }
        }
        file.delete();
    }

    @BeforeEach
    public void setupEach() {
        engine = WebQueryEngine.fromIndex(crawl.index);
    }

    // The pages in a result, as sorted file names relative to the test web.
    private static Set<String> names(Collection<Page> pages) {
        Set<String> result = new TreeSet<>();
        for (Page page : pages) {
            try {
                File file = new File(page.getURL().toURI());
                String relative = dir.toPath().relativize(file.toPath())
                        .toString().replace(File.separatorChar, '/');
                result.add(relative);
            } catch (Exception e) {
                throw new AssertionError(e);
            }
        }
        return result;
    }

    // Checks that a query matches exactly the named pages and nothing else.
    private void check(String query, String... expected) {
        assertEquals(new TreeSet<>(Arrays.asList(expected)), names(engine.query(query)), query);
    }

    // ---- crawler ----

    @Test
    public void testWebCrawler() {
        // index, a, sub/b and empty are read; missing.html fails; the orphan is never found.
        assertEquals(4, crawl.crawled);
        assertEquals(1, crawl.failed);
        assertEquals(4, crawl.index.pageCount());
        check("orphanword");
    }

    @Test
    public void crawlerDropsFragmentsAndResolvesRelativeLinks() {
        int aPages = 0;
        for (int id = 0; id < crawl.index.pageCount(); id++) {
            String url = crawl.index.getUrl(id);
            assertFalse(url.contains("#"), url);
            if (url.endsWith("/a.html")) {
                aPages++;
            }
        }
        assertEquals(1, aPages); // a.html#top and a.html#bottom are one page
        check("only", "sub/b.html"); // reached through a relative link
    }

    @Test
    public void crawlerHandlesDuplicateAndUnreadableStartUrls() throws Exception {
        URL a = new File(dir, "a.html").toURI().toURL();
        assertEquals(4, WebCrawler.crawl(Arrays.asList(a, a)).index.pageCount());

        URL none = new File(dir, "nothing.html").toURI().toURL();
        WebCrawler.Result result = WebCrawler.crawl(Collections.singletonList(none));
        assertEquals(1, result.failed);
        assertEquals(0, result.index.pageCount());
    }

    @Test
    public void crawlerDropsFragmentsFromStartingUrls() throws Exception {
        URL start = new File(dir, "index.html").toURI().toURL();
        URL fragment = new URL(start.toString() + "#top");

        // Both starting URLs refer to the same page.
        WebCrawler.Result result = WebCrawler.crawl(Arrays.asList(start, fragment));
        assertEquals(4, result.crawled);
        assertEquals(4, result.index.pageCount());
        for (int id = 0; id < result.index.pageCount(); id++) {
            assertFalse(result.index.getUrl(id).contains("#"));
        }
    }

    @Test
    public void crawlerHandlesMultipleStartingPages() throws Exception {
        URL start = new File(dir, "index.html").toURI().toURL();
        URL orphan = new File(dir, "orphan.html").toURI().toURL();

        // The orphan is unreachable from index.html, but is now a starting page.
        WebCrawler.Result result = WebCrawler.crawl(Arrays.asList(start, orphan));
        assertEquals(5, result.crawled);
        assertEquals(5, result.index.pageCount());
        WebQueryEngine fresh = WebQueryEngine.fromIndex(result.index);
        assertEquals(1, fresh.query("orphanword").size());
    }

    // ---- what a word is ----

    @Test
    public void wordsAreCaseInsensitive() {
        check("hoojiedoober", "index.html");
        check("HoojieDOOBER", "index.html");
    }

    @Test
    public void tagsAndPunctuationSeparateWords() {
        check("foo", "index.html");
        check("bar", "index.html");
        check("foobar"); // <b>foo</b>bar is two words
        check("don", "a.html"); // don't -> don, t
        check("20", "a.html"); // VIC-20 -> vic, 20
    }

    @Test
    public void scriptAndStyleAreNotIndexed() {
        check("secretscriptword");
        check("function");
        check("background");
    }

    @Test
    public void titlesAreIndexedAndStored() {
        check("page", "index.html", "a.html");
        for (Page page : engine.query("hoojiedoober")) {
            assertEquals("Home Page", page.getTitle());
        }
        for (Page page : engine.query("only")) {
            assertEquals("", page.getTitle());
        }
    }

    @Test
    public void wordsSplitAcrossTextChunksStayWhole() throws Exception {
        // The parser may split text mid-word; feed the handler that directly.
        CrawlingMarkupHandler handler = new CrawlingMarkupHandler();
        handler.setCurrentUrl(new URL("file:/chunked.html"));
        handler.handleDocumentStart(0, 1, 1);
        for (String chunk : new String[] {"say hoojie", "doober now"}) {
            handler.handleText(chunk.toCharArray(), 0, chunk.length(), 1, 1);
        }
        handler.handleCloseElement("b", 1, 1);
        handler.handleText("bar".toCharArray(), 0, 3, 1, 1);
        handler.handleDocumentEnd(0, 0, 1, 1); // ends mid-word: "bar" must survive

        WebIndex index = (WebIndex) handler.getIndex();
        assertEquals(1, index.pagesWith("hoojiedoober").size());
        assertEquals(0, index.pagesWith("hoojie").size());
        assertEquals(1, index.pagesWith("now").size());
        assertEquals(1, index.pagesWith("bar").size());
        assertEquals(0, index.pagesWith("nowbar").size()); // a tag ended the word
    }

    @Test
    public void entitiesAndStandaloneTagsSeparateWords() throws Exception {
        CrawlingMarkupHandler handler = new CrawlingMarkupHandler();
        handler.setCurrentUrl(new URL("file:/entities.html"));
        handler.handleDocumentStart(0, 1, 1);

        // An HTML entity may be split across two text callbacks.
        String first = "cats&am";
        String second = "p;dogs";
        handler.handleText(first.toCharArray(), 0, first.length(), 1, 1);
        handler.handleText(second.toCharArray(), 0, second.length(), 1, 1);

        // A standalone tag should also separate words.
        handler.handleStandaloneElement("br", Collections.emptyMap(), false, 1, 1);
        String last = "birds";
        handler.handleText(last.toCharArray(), 0, last.length(), 1, 1);
        handler.handleDocumentEnd(0, 0, 1, 1);

        WebIndex index = (WebIndex) handler.getIndex();
        assertEquals(1, index.pagesWith("cats").size());
        assertEquals(1, index.pagesWith("dogs").size());
        assertEquals(1, index.pagesWith("birds").size());
        assertEquals(0, index.pagesWith("amp").size());
        assertEquals(0, index.pagesWith("dogsbirds").size());

        // The three words should occupy consecutive positions.
        assertEquals(0, index.positionsOf("cats", 0).get(0));
        assertEquals(1, index.positionsOf("dogs", 0).get(0));
        assertEquals(2, index.positionsOf("birds", 0).get(0));
    }

    @Test
    public void positionsCountWordsStartingAtZero() {
        WebIndex index = crawl.index;
        for (int id = 0; id < index.pageCount(); id++) {
            if (index.getUrl(id).endsWith("/sub/b.html")) {
                // "john paul ringo george": john is word 0 and george is word 3.
                assertEquals(0, index.positionsOf("john", id).get(0));
                assertEquals(3, index.positionsOf("george", id).get(0));
            }
        }
    }

    // ---- queries ----

    @Test
    public void testWebQuery() {
        check("hoojiedoober", "index.html");
        check("ringo", "a.html", "sub/b.html");
        check("zzzzzz");
    }

    @Test
    public void andOrAndNesting() {
        check("(cats & dogs)", "index.html");
        check("(dogs & ringo)");
        check("(dogs | george)", "index.html", "a.html", "sub/b.html");
        check("((cats & dogs) | vic)", "index.html", "a.html");
        check("((john & cats) & george)", "sub/b.html");
        check("(cats&dogs)", "index.html"); // spaces are optional
        check("(CATS & Dogs)", "index.html"); // case does not matter

        // A page satisfying both sides should only appear once.
        check("(cats | cats)", "index.html", "sub/b.html");
        assertEquals(2, engine.query("(cats | cats)").size());
    }

    @Test
    public void negation() {
        check("!cats", "a.html", "empty.html"); // an empty page lacks every word
        check("!zzzzzz", "index.html", "a.html", "sub/b.html", "empty.html");
        check("(cats & !dogs)", "sub/b.html");
        check("(cats | !cats)", "index.html", "a.html", "sub/b.html", "empty.html");
        check("!(dogs | ringo)", "empty.html"); // negating a whole query
        check("!\"john paul george\"", "index.html", "sub/b.html", "empty.html");
        check("!!cats", "index.html", "sub/b.html");
    }

    @Test
    public void phrases() {
        check("\"john paul george\"", "a.html");
        check("\"john paul\"", "a.html", "sub/b.html");
        check("\"paul john\""); // order matters
        check("\"john george\""); // adjacency matters
        check("\"john paul george ringo and then some more words\""); // longer than a page
        check("\"vic 20\"", "a.html"); // same word rules as pages
        check("\"don't stop\"", "a.html");
        check("\"cats\"", "index.html", "sub/b.html"); // one word is just a word
        check("(\"john paul\" & !vic)", "sub/b.html");
    }

    @Test
    public void repeatedWordPhrases() {
        WebIndex index = new WebIndex();
        int one = index.idFor("file:/one.html");
        int two = index.idFor("file:/two.html");

        // Page one contains "cat cat dog cat".
        index.add("cat", one, 0);
        index.add("cat", one, 1);
        index.add("dog", one, 2);
        index.add("cat", one, 3);

        // Page two contains "cat dog cat".
        index.add("cat", two, 0);
        index.add("dog", two, 1);
        index.add("cat", two, 2);

        WebQueryEngine fresh = WebQueryEngine.fromIndex(index);

        // Only page one contains two consecutive occurrences of cat.
        Collection<Page> results = fresh.query("\"cat cat\"");
        assertEquals(1, results.size());
        assertEquals("file:/one.html", results.iterator().next().getURL().toString());

        // Neither page contains three consecutive occurrences of cat.
        assertEquals(0, fresh.query("\"cat cat cat\"").size());

        // Both pages contain this phrase.
        assertEquals(2, fresh.query("\"cat dog cat\"").size());
    }

    @Test
    public void implicitAnd() {
        check("cats dogs", "index.html");
        check("cats !dogs", "sub/b.html");
        check("\"john paul george\" vic", "a.html");
        check("hoojiedoober (cats | zzzzzz) !ringo", "index.html");
        check("cats zzzzzz");
    }

    @Test
    public void badQueriesReturnNothingInsteadOfThrowing() {
        String[] bad = {"(cats", "cats)", "()", "(cats &)", "(& cats)", "(cats dogs)",
            "& cats", "cats |", "!", "(!)", "cats | dogs", "(a & b & c)", "\"\"", "@#$%"};
        for (String query : bad) {
            try {
                assertEquals(0, engine.query(query).size(), query);
            } catch (RuntimeException e) {
                fail(e + " for: " + query);
            }
        }
        assertEquals(0, engine.query("").size());
        assertEquals(0, engine.query("   ").size());
        assertEquals(0, engine.query(null).size());
        check("\"john paul george", "a.html"); // an unterminated quote runs to the end
    }

    // ---- the index and its parts ----

    @Test
    public void anIndexSurvivesSavingAndLoading() throws Exception {
        File file = File.createTempFile("webcrawlertest", ".db");
        try {
            crawl.index.save(file.getPath());
            WebIndex loaded = (WebIndex) Index.load(file.getPath());
            assertEquals(crawl.index.pageCount(), loaded.pageCount());
            assertEquals(crawl.index.wordCount(), loaded.wordCount());
            WebQueryEngine fresh = WebQueryEngine.fromIndex(loaded);
            for (String query : new String[] {"cats", "(cats & dogs)", "!cats", "\"john paul george\""}) {
                assertEquals(names(engine.query(query)), names(fresh.query(query)), query);
            }
        } finally {
            file.delete();
        }
    }

    @Test
    public void webIndexStoresPagesWordsAndPositions() {
        WebIndex index = new WebIndex();
        int one = index.idFor("file:/one.html");
        int two = index.idFor("file:/two.html");
        assertEquals(one, index.idFor("file:/one.html")); // ids are stable
        assertEquals(2, index.pageCount());

        index.add("cat", one, 0);
        index.add("cat", one, 5);
        index.add("cat", two, 2);
        assertEquals(2, index.pagesWith("cat").size());
        assertEquals(2, index.positionsOf("cat", one).size());
        assertNull(index.positionsOf("cat", 99));
        assertEquals(0, index.pagesWith("bird").size());

        index.pagesWith("cat").clear(); // a returned set is a copy
        assertEquals(2, index.pagesWith("cat").size());

        index.setTitle(one, "One");
        assertEquals("One", index.getTitle(one));
        assertEquals("", index.getTitle(two));
    }

    @Test
    public void intListGrowsSearchesAndTrims() {
        IntList list = new IntList();
        for (int i = 0; i < 100; i++) {
            list.add(i * 2); // 0, 2, ... 198: always added in increasing order
        }
        assertEquals(100, list.size());
        assertTrue(list.contains(0) && list.contains(100) && list.contains(198));
        assertFalse(list.contains(1) || list.contains(199) || list.contains(-2));
        list.trim();
        assertEquals(198, list.get(99));
        list.add(200); // still usable after trimming
        assertEquals(101, list.size());
        try {
            list.get(101);
            fail("expected IndexOutOfBoundsException");
        } catch (IndexOutOfBoundsException expected) {
            // fine
        }
    }

    @Test
    public void emptyIntListCanGrowAfterTrimming() {
        IntList list = new IntList();

        // Trimming an empty list should not prevent future additions.
        list.trim();
        list.add(10);
        assertEquals(1, list.size());
        assertEquals(10, list.get(0));
    }

    @Test
    public void pagesAreEqualWhenTheirUrlsAre() throws Exception {
        Page a = new Page(new URL("file:/same.html"), "One");
        Page b = new Page(new URL("file:/same.html"), "Two");
        assertEquals(a, b);
        assertEquals(a.hashCode(), b.hashCode());
        assertFalse(a.equals(new Page(new URL("file:/other.html"))));
        assertNull(Page.of("not a url", "t"));
        assertNotNull(Page.of("file:/ok.html", "t"));
    }
}
