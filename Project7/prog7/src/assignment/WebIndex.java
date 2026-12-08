package assignment;

import java.io.Serializable;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * An inverted index over the crawled pages.
 *
 * <h2>What it stores</h2>
 *
 * The central structure maps a word to the pages it appears on, and for each of those
 * pages to the positions it appears at:
 *
 * <pre>
 *     word -&gt; (page id -&gt; positions of the word on that page)
 * </pre>
 *
 * This is an inverted index: rather than asking each page what words it has, which
 * would mean reading every page for every query, it asks each word what pages it is
 * on. A one word query is then a single hash lookup rather than a scan of the web.
 *
 * <h2>Why pages are numbered instead of named</h2>
 *
 * Pages are identified inside the index by a small integer id, with a separate list
 * holding the URL each id stands for. Two reasons.
 *
 * The first is correctness. The obvious key for a page is its {@link java.net.URL},
 * but {@code URL.equals} and {@code URL.hashCode} resolve host names to IP addresses
 * before comparing. That makes them slow, makes them depend on the network, and makes
 * two different URLs compare equal when their hosts happen to share an address. A URL
 * is a bad hash key, so the index never uses one as a key.
 *
 * The second is space. The same page appears in the posting map of every distinct word
 * on it, so whatever identifies a page is repeated thousands of times. An Integer key
 * is far cheaper than a String key, and the small ones are shared by Java's own
 * Integer cache.
 *
 * Numbering pages also makes negation cheap: the pages that do not contain a word are
 * just the ids from 0 up to the page count that are missing from its posting map, with
 * no need to store a separate set of everything.
 *
 * <h2>Cost</h2>
 *
 * Let n be the number of pages, w the number of distinct words and t the total number
 * of words read across all pages.
 *
 * <ul>
 *   <li>Adding one occurrence is O(1) expected: two hash lookups and an amortized
 *       O(1) append to an {@link IntList}.</li>
 *   <li>Building the whole index is therefore O(t) expected.</li>
 *   <li>Looking up the pages for a word is O(1) expected.</li>
 *   <li>Space is O(t) for the positions plus O(w) for the words, which is the same
 *       order as the text itself.</li>
 * </ul>
 */
public class WebIndex extends Index {
    /**
     * Needed for Serialization (provided by Index) - don't remove this!
     */
    private static final long serialVersionUID = 1L;

    /** word -&gt; (page id -&gt; the positions of that word on that page). */
    private final HashMap<String, HashMap<Integer, IntList>> postings;

    /** page id -&gt; the URL string of that page. */
    private final ArrayList<String> pageUrls;

    /** URL string -&gt; page id, so a page seen twice is not stored twice. */
    private final HashMap<String, Integer> pageIds;

    /** page id -&gt; the page's title, used to make results readable. */
    private final ArrayList<String> pageTitles;

    public WebIndex() {
        postings = new HashMap<>();
        pageUrls = new ArrayList<>();
        pageIds = new HashMap<>();
        pageTitles = new ArrayList<>();
    }

    /**
     * Returns the id for a URL, assigning a new one if this is the first time it has
     * been seen.
     *
     * @param url the page's URL, as a string
     * @return the page's id
     */
    public int idFor(String url) {
        Integer existing = pageIds.get(url);
        if (existing != null) {
            return existing;
        }
        int id = pageUrls.size();
        pageUrls.add(url);
        pageTitles.add("");
        pageIds.put(url, id);
        return id;
    }

    /** Records a page's title, for display in the results list. */
    public void setTitle(int pageId, String title) {
        if (pageId >= 0 && pageId < pageTitles.size() && title != null) {
            pageTitles.set(pageId, title);
        }
    }

    /** @return the title recorded for a page, or an empty string if it had none. */
    public String getTitle(int pageId) {
        if (pageId < 0 || pageId >= pageTitles.size()) {
            return "";
        }
        return pageTitles.get(pageId);
    }

    /** @return the URL string of a page id. */
    public String getUrl(int pageId) {
        return pageUrls.get(pageId);
    }

    /** @return how many pages are in the index. */
    public int pageCount() {
        return pageUrls.size();
    }

    /** @return how many distinct words are in the index. */
    public int wordCount() {
        return postings.size();
    }

    /**
     * Records that a word occurs on a page at a position.
     *
     * Positions count words, not characters, and start at 0, so the third word on a
     * page is at position 2. Phrase queries rely on consecutive words having
     * consecutive positions.
     *
     * @param word     the word, already lower cased by the handler
     * @param pageId   the page it appeared on
     * @param position how many words came before it on that page
     */
    public void add(String word, int pageId, int position) {
        HashMap<Integer, IntList> pages = postings.get(word);
        if (pages == null) {
            pages = new HashMap<>();
            postings.put(word, pages);
        }
        IntList positions = pages.get(pageId);
        if (positions == null) {
            positions = new IntList();
            pages.put(pageId, positions);
        }
        positions.add(position);
    }

    /**
     * The pages containing a word.
     *
     * @param word a word, lower cased
     * @return the ids of the pages it appears on, empty if the word is unknown
     */
    public Set<Integer> pagesWith(String word) {
        HashMap<Integer, IntList> pages = postings.get(word);
        if (pages == null) {
            return new HashSet<>();
        }
        return new HashSet<>(pages.keySet());
    }

    /**
     * The positions of a word on one page.
     *
     * @return the positions, or null if the word does not occur on that page
     */
    public IntList positionsOf(String word, int pageId) {
        HashMap<Integer, IntList> pages = postings.get(word);
        if (pages == null) {
            return null;
        }
        return pages.get(pageId);
    }

    /** @return the ids of every page in the index, used to answer negations. */
    public Set<Integer> allPages() {
        Set<Integer> every = new HashSet<>();
        for (int id = 0; id < pageUrls.size(); id++) {
            every.add(id);
        }
        return every;
    }

    /**
     * Releases the slack space in every position list.
     *
     * Each {@link IntList} doubles as it grows, so on average a quarter of the space
     * it holds is unused. Called once when the crawl finishes, before the index is
     * written to disk.
     */
    public void compact() {
        for (Map.Entry<String, HashMap<Integer, IntList>> word : postings.entrySet()) {
            for (IntList positions : word.getValue().values()) {
                positions.trim();
            }
        }
    }

    /**
     * Turns page ids into the Page objects the server expects.
     *
     * @param ids the pages a query matched
     * @return those pages, as Page objects carrying their URL and title
     */
    public List<Page> toPages(Set<Integer> ids) {
        List<Page> results = new ArrayList<>();
        for (int id : ids) {
            Page page = Page.of(pageUrls.get(id), getTitle(id));
            if (page != null) {
                results.add(page);
            }
        }
        return results;
    }
}
