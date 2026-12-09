package assignment;

import java.net.MalformedURLException;
import java.net.URL;
import java.util.ArrayList;
import java.util.LinkedList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import org.attoparser.simple.AbstractSimpleMarkupHandler;

/**
 * A markup handler which is called by the Attoparser markup parser as it parses the input;
 * responsible for building the actual web index.
 *
 * <h2>What a word is</h2>
 *
 * A word is a maximal run of letters and digits, as decided by
 * {@link Character#isLetterOrDigit}, lower cased. Everything else, including
 * punctuation, whitespace and symbols, separates words. So {@code don't} indexes as
 * {@code don} and {@code t}, and {@code vic-20} as {@code vic} and {@code 20}.
 * Searching is case insensitive because the query engine lower cases query words the
 * same way.
 *
 * <h2>Two things the parser does that the obvious implementation gets wrong</h2>
 *
 * The parser may split the text of a single tag across several calls to
 * {@link #handleText}, at any point it likes, including the middle of a word. Reading
 * each call in isolation would turn one {@code hoojiedoober} into {@code hoojie} and
 * {@code doober}. So a partial word is held in {@link #pending} between calls and only
 * completed when a non word character actually arrives.
 *
 * A tag boundary does end a word, though: {@code <b>foo</b>bar} is two words, not one.
 * So the pending word is flushed whenever a tag opens or closes.
 *
 * <h2>Script and style</h2>
 *
 * The contents of {@code <script>} and {@code <style>} reach the handler as text, but
 * they are code, not something a person reading the page can see. Indexing them would
 * make a search for {@code function} or {@code background} match most of the web. They
 * are skipped.
 */
public class CrawlingMarkupHandler extends AbstractSimpleMarkupHandler {

    /** The index being built. One handler builds one index across many pages. */
    private final WebIndex index;

    /** Links discovered since the last call to {@link #newURLs}. */
    private final List<URL> discovered;

    /** The page currently being parsed, set by the crawler before it hands us a page. */
    private URL currentUrl;

    /** The id of the current page in the index. */
    private int currentPage;

    /** How many words have been read on the current page so far. */
    private int position;

    /** A word that may continue into the next chunk of text. */
    private final StringBuilder pending;

    /** An entity such as "&amp;" that may continue into the next chunk, or null. */
    private StringBuilder entity;

    /** How deep we are inside tags whose text should not be indexed. */
    private int skipDepth;

    /** Whether we are inside the page's title tag. */
    private boolean inTitle;

    /** The text of the current page's title tag. */
    private final StringBuilder title;

    public CrawlingMarkupHandler() {
        index = new WebIndex();
        discovered = new ArrayList<>();
        pending = new StringBuilder();
        title = new StringBuilder();
        currentPage = -1;
    }

    /**
     * Tells the handler which page it is about to be given.
     *
     * The parser never passes the document's own address to the handler, so without
     * this the handler would have no way to know which page the words it is reading
     * belong to, or what a relative link like {@code ../index.html} is relative to.
     * The crawler calls this immediately before parsing each page.
     *
     * @param url the page about to be parsed
     */
    public void setCurrentUrl(URL url) {
        currentUrl = url;
        // The id is not claimed yet. It is claimed in handleDocumentStart, which the
        // parser only reaches once the page has actually been opened. A page that cannot
        // be read therefore never appears in the index, while a page that was read but
        // holds no text does, because it is a real page that simply does not contain
        // the word in a negative query such as !cats.
        currentPage = -1;
    }

    /**
     * The current page's id, claimed the first time something is actually stored for
     * it. See {@link #setCurrentUrl}.
     */
    private int pageId() {
        if (currentPage < 0 && currentUrl != null) {
            currentPage = index.idFor(currentUrl.toString());
        }
        return currentPage;
    }

    /**
    * This method returns the complete index that has been crawled thus far when called.
    */
    public Index getIndex() {
        return index;
    }

    /**
    * This method returns any new URLs found to the Crawler; upon being called, the set of new URLs
    * should be cleared.
    */
    public List<URL> newURLs() {
        List<URL> found = new LinkedList<>(discovered);
        discovered.clear();
        return found;
    }

    /**
    * Called when the parser first starts reading a document.
    */
    public void handleDocumentStart(long startTimeNanos, int line, int col) {
        // The page opened and is being read, so it is a page of the index even if it
        // turns out to hold no words.
        if (currentUrl != null) {
            pageId();
        }
        position = 0;
        pending.setLength(0);
        entity = null;
        title.setLength(0);
        skipDepth = 0;
        inTitle = false;
    }

    /**
    * Called when the parser finishes reading a document.
    */
    public void handleDocumentEnd(long endTimeNanos, long totalTimeNanos, int line, int col) {
        // A page that ends in the middle of a word still contains that word.
        flushEntity();
        flushPending();
    }

    /**
    * Called at the start of any tag.
    */
    public void handleOpenElement(String elementName, Map<String, String> attributes, int line, int col) {
        // A tag boundary ends whatever word was being read.
        flushEntity();
        flushPending();

        String name = elementName == null ? "" : elementName.toLowerCase(Locale.ROOT);

        if (name.equals("script") || name.equals("style")) {
            skipDepth++;
        } else if (name.equals("title")) {
            inTitle = true;
            title.setLength(0);
        } else if (name.equals("a") && attributes != null) {
            // Attribute names arrive in whatever case the page used them in.
            String href = null;
            for (Map.Entry<String, String> attribute : attributes.entrySet()) {
                if (attribute.getKey() != null
                        && attribute.getKey().toLowerCase(Locale.ROOT).equals("href")) {
                    href = attribute.getValue();
                    break;
                }
            }
            rememberLink(href);
        }
    }

    /**
    * Called at the end of any tag.
    */
    public void handleCloseElement(String elementName, int line, int col) {
        flushEntity();
        flushPending();

        String name = elementName == null ? "" : elementName.toLowerCase(Locale.ROOT);

        if (name.equals("script") || name.equals("style")) {
            if (skipDepth > 0) {
                skipDepth--;
            }
        } else if (name.equals("title")) {
            inTitle = false;
            String text = title.toString().trim();
            if (!text.isEmpty()) {
                index.setTitle(pageId(), text);
            }
        }
    }

    /**
     * Called for void elements such as br, img, hr and input. attoparser reports
     * these as standalone elements, never as an open/close pair, so without this
     * the words on either side of a <br> would be glued into one.
     */
    @Override
    public void handleStandaloneElement(String elementName, Map<String, String> attributes, boolean minimized, int line, int col) {
        flushEntity();
        flushPending();
    }

    /**
    * Called whenever characters are found inside a tag.
    */
    public void handleText(char ch[], int start, int length, int line, int col) {
        if (currentUrl == null) {
            return;
        }
        if (skipDepth > 0) {
            // Inside script or style: not page text, so do not index it.
            return;
        }

        for (int i = start; i < start + length; i++) {
            char c = ch[i];

            if (inTitle && title.length() < 300) {
                title.append(c);
            }

            if (entity != null) {
                if (c == ';') {
                    String decoded = decodeEntity(entity.toString());
                    if (decoded != null) {
                        entity = null;
                        for (int k = 0; k < decoded.length(); k++) {
                            addChar(decoded.charAt(k));
                        }
                    } else {
                        flushEntity();      // unknown name: it is literal text
                        addChar(';');
                    }
                    continue;
                }
                if ((Character.isLetterOrDigit(c) || c == '#') && entity.length() < 10) {
                    entity.append(c);
                    continue;
                }
                flushEntity();              // not an entity after all; fall through
            }
            if (c == '&') {
                entity = new StringBuilder();
            } else {
                addChar(c);
            }
        }
    }

    /** Adds one visible character to the word being built, or ends the word. */
    private void addChar(char c) {
        if (Character.isLetterOrDigit(c)) {
            pending.append(Character.toLowerCase(c));
        } else {
            flushPending();
        }
    }

    /** Treats a half-read entity as the literal text it turned out to be. */
    private void flushEntity() {
        if (entity != null) {
            String literal = entity.toString();
            entity = null;
            addChar('&');
            for (int k = 0; k < literal.length(); k++) {
                addChar(literal.charAt(k));
            }
        }
    }

    /** The text an entity name stands for, or null if it is not one we know. */
    private static String decodeEntity(String name) {
        try {
            if (name.startsWith("#x") || name.startsWith("#X")) {
                return new String(Character.toChars(Integer.parseInt(name.substring(2), 16)));
            }
            if (name.startsWith("#")) {
                return new String(Character.toChars(Integer.parseInt(name.substring(1))));
            }
        } catch (IllegalArgumentException e) {
            return null;
        }
        switch (name) {
            case "amp": return "&";   case "lt": return "<";    case "gt": return ">";
            case "quot": return "\""; case "apos": return "'";  case "nbsp": return " ";
            case "copy": return "\u00a9"; case "reg": return "\u00ae";
            case "eacute": return "\u00e9"; case "egrave": return "\u00e8";
            case "agrave": return "\u00e0"; case "uuml": return "\u00fc";
            case "ouml": return "\u00f6";   case "auml": return "\u00e4";
            case "ntilde": return "\u00f1"; case "ccedil": return "\u00e7";
            default: return null;
        }
    }

    /** Writes the word being built, if any, into the index and clears the buffer. */
    private void flushPending() {
        if (pending.length() == 0 || currentUrl == null) {
            pending.setLength(0);
            return;
        }
        index.add(pending.toString(), pageId(), position);
        position++;
        pending.setLength(0);
    }

    /**
     * Turns a link's href into an absolute URL and queues it, if it is one we should
     * follow.
     *
     * Relative links are resolved against the page they were found on, which is what
     * {@code new URL(context, spec)} does. Fragments are dropped, because
     * {@code page.html#part2} is the same document as {@code page.html} and crawling
     * it twice would double the work.
     */
    private void rememberLink(String href) {
        if (href == null || currentUrl == null) {
            return;
        }
        String target = href.trim();
        if (target.isEmpty() || target.startsWith("#")) {
            return;
        }

        try {
            URL resolved = new URL(currentUrl, target);
            if (!shouldFollow(resolved)) {
                return;
            }
            // Drop the fragment so one page is not crawled once per anchor on it.
            URL clean = new URL(resolved.getProtocol(), resolved.getHost(),
                                resolved.getPort(), resolved.getFile());
            discovered.add(clean);
        } catch (MalformedURLException e) {
            // A link we cannot parse is a link we cannot crawl. Skip it.
        }
    }

    /**
     * Whether a link is worth fetching.
     *
     * Links to images, archives and stylesheets are skipped. They are not HTML, so
     * parsing them as markup produces nothing useful, and on the larger test web they
     * are most of the files. Anything without an extension, or with an extension that
     * looks like a page, is followed.
     */
    private boolean shouldFollow(URL url) {
        String protocol = url.getProtocol();
        if (protocol == null) {
            return false;
        }
        protocol = protocol.toLowerCase(Locale.ROOT);
        if (!protocol.equals("file") && !protocol.equals("http") && !protocol.equals("https")) {
            return false;
        }

        String path = url.getPath();
        if (path == null || path.isEmpty() || path.endsWith("/")) {
            return true;
        }

        int lastSlash = path.lastIndexOf('/');
        String name = lastSlash < 0 ? path : path.substring(lastSlash + 1);
        int dot = name.lastIndexOf('.');
        if (dot < 0) {
            // No extension at all, so it is probably a directory or a generated page.
            return true;
        }

        String extension = name.substring(dot + 1).toLowerCase(Locale.ROOT);
        return extension.equals("html") || extension.equals("htm")
                || extension.equals("xhtml") || extension.equals("shtml")
                || extension.equals("php") || extension.equals("asp")
                || extension.equals("jsp") || extension.equals("txt");
    }
}
