//package assignment;
 
import java.io.File;
import java.nio.file.Files;
import java.util.*;
 
/**
 * Randomized end-to-end test, as suggested in section 5 of the assignment.
 *
 * Generates a random web of HTML pages with randomly chosen words and links, crawls it
 * with WebCrawler, then fires random queries at the WebQueryEngine and compares every
 * answer against a brute force oracle that works directly on the generated word lists
 * and shares no code with the index.
 *
 * Usage: java assignment.RandomWebTest [pages] [queries] [seed]
 */
public class RandomWebTest {
    static final String[] VOCAB = new String[40];
    static { for (int i = 0; i < VOCAB.length; i++) VOCAB[i] = "w" + i; }
 
    /** A generated query: its text, and a brute-force evaluation against one page. */
    interface Q { String text(); boolean matches(List<String> page); }
 
    static Random rnd;
 
    public static void main(String[] args) throws Exception {
        int pages = args.length > 0 ? Integer.parseInt(args[0]) : 300;
        int queries = args.length > 1 ? Integer.parseInt(args[1]) : 2000;
        long seed = args.length > 2 ? Long.parseLong(args[2]) : 314;
        rnd = new Random(seed);
 
        File dir = Files.createTempDirectory("randweb").toFile();
        List<List<String>> content = new ArrayList<>();
        for (int p = 0; p < pages; p++) {
            List<String> words = new ArrayList<>();
            int n = p % 17 == 0 ? 0 : 1 + rnd.nextInt(60); // some pages are empty
            for (int i = 0; i < n; i++) words.add(VOCAB[rnd.nextInt(VOCAB.length)]);
            content.add(words);
 
            StringBuilder html = new StringBuilder("<html><body>");
            // Words are separated by assorted punctuation/tags to exercise the lexer.
            String[] seps = {" ", ", ", " <b>", "</b> ", ". ", "\n", " - "};
            for (String w : words) {
                String shown = rnd.nextInt(4) == 0 ? w.toUpperCase() : w;
                html.append(shown);
                String sep = seps[rnd.nextInt(seps.length)];
                html.append(sep.startsWith(" <b>") ? " " : sep);
            }
            html.append("<script>w1 w2 w3 var x</script><style>w4 {}</style>");
            html.append("<a href='p").append((p + 1) % pages).append(".html#frag'>next</a>");
            for (int k = 0; k < 3; k++) {
                html.append("<A HREF=\"p").append(rnd.nextInt(pages)).append(".html\">l</A>");
            }
            html.append("</body></html>");
            Files.write(new File(dir, "p" + p + ".html").toPath(), html.toString().getBytes());
        }
 
        long t0 = System.currentTimeMillis();
        WebCrawler.main(new String[] {new File(dir, "p0.html").toURI().toURL().toString()});
        System.out.println("crawl total: " + (System.currentTimeMillis() - t0) + " ms");
 
        WebIndex index = (WebIndex) Index.load("index.db");
        WebQueryEngine engine = WebQueryEngine.fromIndex(index);
 
        int bad = 0;
        long qt = 0;
        for (int i = 0; i < queries; i++) {
            Q q = topLevel();
            Set<String> expected = new TreeSet<>();
            for (int p = 0; p < pages; p++) {
                if (q.matches(content.get(p))) {
                    expected.add(new File(dir, "p" + p + ".html").toURI().toURL().toString().replace("file:/", "file:/"));
                }
            }
            long s = System.nanoTime();
            Collection<Page> got = engine.query(q.text());
            qt += System.nanoTime() - s;
            Set<String> actual = new TreeSet<>();
            for (Page pg : got) actual.add(pg.getURL().toString());
            if (!expected.equals(actual)) {
                if (bad++ < 5) {
                    System.out.println("MISMATCH for: " + q.text());
                    System.out.println("  expected " + expected.size() + ", got " + actual.size());
                }
            }
        }
        System.out.printf("%d queries, %d mismatches, avg %.3f ms/query%n",
                queries, bad, qt / 1e6 / queries);
        if (bad > 0) System.exit(1);
    }
 
    /** Query -> Query' Query | Query': implicit and is only legal at the top level. */
    static Q topLevel() {
        int n = 1 + rnd.nextInt(3);
        List<Q> parts = new ArrayList<>();
        StringBuilder text = new StringBuilder();
        for (int i = 0; i < n; i++) {
            Q part = randomQuery(3);
            parts.add(part);
            text.append(i == 0 ? "" : " ").append(part.text());
        }
        return q(text.toString(), page -> {
            for (Q part : parts) if (!part.matches(page)) return false;
            return true;
        });
    }
 
    static String w() { return VOCAB[rnd.nextInt(VOCAB.length)]; }
 
    /** A random query in the full grammar, with its oracle. */
    static Q randomQuery(int depth) {
        int pick = rnd.nextInt(depth <= 0 ? 4 : 7);
        switch (pick) {
            case 0: case 1: { // word, sometimes with odd casing
                String word = w();
                String text = rnd.nextBoolean() ? word.toUpperCase() : word;
                return q(text, page -> page.contains(word));
            }
            case 2: { // negated word
                String word = w();
                return q("!" + word, page -> !page.contains(word));
            }
            case 3: { // phrase of 2-3 words, biased toward ones that really occur
                int len = 2 + rnd.nextInt(2);
                List<String> words = new ArrayList<>();
                for (int i = 0; i < len; i++) words.add(w());
                return q("\"" + String.join(" ", words) + "\"", page -> hasPhrase(page, words));
            }
            case 4: case 5: { // ( a & b ) or ( a | b )
                Q a = randomQuery(depth - 1), b = randomQuery(depth - 1);
                boolean and = rnd.nextBoolean();
                return q("(" + a.text() + (and ? " & " : " | ") + b.text() + ")",
                        page -> and ? a.matches(page) && b.matches(page)
                                    : a.matches(page) || b.matches(page));
            }
            default: { // negation of an arbitrary query (karma)
                Q a = randomQuery(depth - 1);
                return q("!(" + a.text() + " & " + a.text() + ")", page -> !a.matches(page));
            }
        }
    }
 
    interface M { boolean test(List<String> page); }
    static Q q(String text, M m) {
        return new Q() {
            public String text() { return text; }
            public boolean matches(List<String> page) { return m.test(page); }
        };
    }
 
    static boolean hasPhrase(List<String> page, List<String> phrase) {
        outer:
        for (int i = 0; i + phrase.size() <= page.size(); i++) {
            for (int j = 0; j < phrase.size(); j++) {
                if (!page.get(i + j).equals(phrase.get(j))) continue outer;
            }
            return true;
        }
        return false;
    }
}
 
