package assignment;

import java.io.InputStreamReader;
import java.net.MalformedURLException;
import java.net.URL;
import java.util.HashSet;
import java.util.LinkedList;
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

        // Pages waiting to be parsed, and every page ever queued, so none is done twice.
        Queue<URL> remaining = new LinkedList<>();
        Set<String> seen = new HashSet<>();

        for (String url : args) {
            try {
                URL parsed = new URL(url);
                if (seen.add(parsed.toString())) {
                    remaining.add(parsed);
                }
            } catch (MalformedURLException e) {
                // Throw this one out!
                System.err.printf("Error: URL '%s' was malformed and will be ignored!%n", url);
            }
        }

        // Create a parser from the attoparser library, and our handler for markup.
        ISimpleMarkupParser parser = new SimpleMarkupParser(ParseConfiguration.htmlConfiguration());
        CrawlingMarkupHandler handler = new CrawlingMarkupHandler();

        long start = System.currentTimeMillis();
        int crawled = 0;
        int failed = 0;

        try {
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

            Index index = handler.getIndex();
            if (index instanceof WebIndex) {
                // Give back the slack space in the position lists before writing to disk.
                ((WebIndex) index).compact();
            }
            index.save(INDEX_FILE);

            long elapsed = System.currentTimeMillis() - start;
            System.out.printf("Crawled %d pages (%d skipped) in %.1f s.%n",
                    crawled, failed, elapsed / 1000.0);
            if (index instanceof WebIndex) {
                WebIndex web = (WebIndex) index;
                System.out.printf("Indexed %d pages and %d distinct words. Saved to %s.%n",
                        web.pageCount(), web.wordCount(), INDEX_FILE);
            }
        } catch (Exception e) {
            System.err.println("Error: Index generation failed!");
            e.printStackTrace();
            System.exit(1);
        }
    }
}
