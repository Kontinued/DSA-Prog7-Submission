package assignment;

import java.io.InputStreamReader;
import java.net.MalformedURLException;
import java.net.URL;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.LinkedList;
import java.util.List;
import java.util.Queue;
import java.util.Set;

import org.attoparser.config.ParseConfiguration;
import org.attoparser.simple.ISimpleMarkupParser;
import org.attoparser.simple.SimpleMarkupParser;

/**
 * The entry-point for WebCrawler; takes in a list of URLs to start crawling from and saves an index
 * to index.db.
 *
 * The crawl is a breadth first search over the link graph. Pages come off a queue, are
 * parsed, and every link found on them is added to the back of the queue.
 *
 * Two changes to the version we were given were necessary to make it work at all:
 *
 * <ul>
 *   <li>It keeps a set of the URLs it has already queued. The original added every
 *       link it found without checking, so two pages that link to each other put the
 *       crawl into an infinite loop. On the larger test web, where nearly every page
 *       links back to an index, it never finishes.</li>
 *   <li>It tells the handler which page is about to be parsed. The parser does not
 *       pass a document's address to its handler, so without this the handler cannot
 *       tell which page a word belongs to, nor resolve a relative link.</li>
 * </ul>
 *
 * A page that cannot be read is skipped rather than killing the crawl. A mirrored
 * site has broken links in it, and losing the whole index to one of them is not
 * acceptable.
 */
public class WebCrawler {

    /** Where the index is written, as the assignment requires. */
    private static final String INDEX_FILE = "index.db";

    /** What a crawl produced: the index, and how many pages were read or skipped. */
    public static class Result {
        public final WebIndex index;
        public final int crawled;
        public final int failed;

        Result(WebIndex index, int crawled, int failed) {
            this.index = index;
            this.crawled = crawled;
            this.failed = failed;
        }
    }

    /**
     * Crawls breadth first from the given URLs and returns the index, without touching
     * the disk. main uses this and then saves the result; tests use it directly.
     *
     * @param starts the URLs to start from; duplicates are crawled once
     * @return the index and the crawl's counts
     */
    public static Result crawl(Collection<URL> starts) {
        // Pages waiting to be parsed, and every page ever queued, so none is done twice.
        Queue<URL> remaining = new LinkedList<>();
        Set<String> seen = new HashSet<>();
        for (URL url : starts) {
            if (seen.add(url.toString())) {
                remaining.add(url);
            }
        }

        // Create a parser from the attoparser library, and our handler for markup.
        ISimpleMarkupParser parser = new SimpleMarkupParser(ParseConfiguration.htmlConfiguration());
        CrawlingMarkupHandler handler = new CrawlingMarkupHandler();

        int crawled = 0;
        int failed = 0;

        while (!remaining.isEmpty()) {
            URL next = remaining.poll();

            try {
                // The handler has to know whose words these are before it reads them.
                handler.setCurrentUrl(next);
                // try-with-resources: every page opens a stream, and on a web of tens
                // of thousands of pages leaving them open exhausts the process's file
                // handles long before the crawl ends.
                try (InputStreamReader reader = new InputStreamReader(next.openStream())) {
                    parser.parse(reader, handler);
                }
                crawled++;
            } catch (Exception e) {
                // A page that will not open or will not parse is skipped. A mirrored
                // site contains broken links, and one of them should not cost us the
                // entire crawl.
                failed++;
                continue;
            }

            // Add any new URLs we have not already queued.
            for (URL found : handler.newURLs()) {
                if (seen.add(found.toString())) {
                    remaining.add(found);
                }
            }
        }

        return new Result((WebIndex) handler.getIndex(), crawled, failed);
    }

    /**
    * The WebCrawler's main method starts crawling a set of pages.  You can change this method as
    * you see fit, as long as it takes URLs as inputs and saves an Index at "index.db".
    */
    public static void main(String[] args) {
        // Basic usage information
        if (args.length == 0) {
            System.err.println("Error: No URLs specified.");
            System.exit(1);
        }

        List<URL> starts = new ArrayList<>();
        for (String url : args) {
            try {
                starts.add(new URL(url));
            } catch (MalformedURLException e) {
                // Throw this one out!
                System.err.printf("Error: URL '%s' was malformed and will be ignored!%n", url);
            }
        }

        long start = System.currentTimeMillis();

        try {
            Result result = crawl(starts);
            Index index = result.index;

            // Give back the slack space in the position lists before writing to disk.
            result.index.compact();
            index.save(INDEX_FILE);

            long elapsed = System.currentTimeMillis() - start;
            System.out.printf("Crawled %d pages (%d skipped) in %.1f s.%n",
                    result.crawled, result.failed, elapsed / 1000.0);
            System.out.printf("Indexed %d pages and %d distinct words. Saved to %s.%n",
                    result.index.pageCount(), result.index.wordCount(), INDEX_FILE);
        } catch (Exception e) {
            System.err.println("Error: Index generation failed!");
            e.printStackTrace();
            System.exit(1);
        }
    }
}
