package assignment;

import java.io.Serializable;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

// An inverted index over the crawled pages.
public class WebIndex extends Index {
    // Needed for Serialization (provided by Index).
    private static final long serialVersionUID = 1L;

    // The positions of that word on that page.
    private final HashMap<String, HashMap<Integer, IntList>> postings;

    // The URL string of that page.
    private final ArrayList<String> pageUrls;

    // Page id, so a page seen twice is not stored twice.
    private final HashMap<String, Integer> pageIds;

    // The page's title, used to make results readable.
    private final ArrayList<String> pageTitles;

    public WebIndex() {
        postings = new HashMap<>();
        pageUrls = new ArrayList<>();
        pageIds = new HashMap<>();
        pageTitles = new ArrayList<>();
    }

    // Returns the id for a URL, assigning a new one if this is the first time it has been seen.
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

    // Records a page's title, for display in the results list. 
    public void setTitle(int pageId, String title) {
        if (pageId >= 0 && pageId < pageTitles.size() && title != null) {
            pageTitles.set(pageId, title);
        }
    }

    // Returns the title recorded for a page, or an empty string if it had none.
    public String getTitle(int pageId) {
        if (pageId < 0 || pageId >= pageTitles.size()) {
            return "";
        }
        return pageTitles.get(pageId);
    }

    // Returns the URL string of a page id.
    public String getUrl(int pageId) {
        return pageUrls.get(pageId);
    }

    // Returns how many pages are in the index.
    public int pageCount() {
        return pageUrls.size();
    }

    // Returns how many distinct words are in the index.
    public int wordCount() {
        return postings.size();
    }

    // Records that a word occurs on a page at a position.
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

    // The pages containing a word.
    public Set<Integer> pagesWith(String word) {
        HashMap<Integer, IntList> pages = postings.get(word);
        if (pages == null) {
            return new HashSet<>();
        }
        return new HashSet<>(pages.keySet());
    }

    // The positions of a word on one page.
    public IntList positionsOf(String word, int pageId) {
        HashMap<Integer, IntList> pages = postings.get(word);
        if (pages == null) {
            return null;
        }
        return pages.get(pageId);
    }

   // Returns the ids of every page in the index, used to answer negations.
    public Set<Integer> allPages() {
        Set<Integer> every = new HashSet<>();
        for (int id = 0; id < pageUrls.size(); id++) {
            every.add(id);
        }
        return every;
    }

    // Releases the slack space in every position list.
    public void compact() {
        for (Map.Entry<String, HashMap<Integer, IntList>> word : postings.entrySet()) {
            for (IntList positions : word.getValue().values()) {
                positions.trim();
            }
        }
    }

    // Turns page ids into the Page objects the server expects.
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
