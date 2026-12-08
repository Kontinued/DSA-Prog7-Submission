package assignment;

import java.net.MalformedURLException;
import java.net.URL;

/**
 * The Page class holds anything that the QueryEngine returns to the server.  The field and method
 * we provided here is the bare minimum requirement to be a Page - feel free to add anything you
 * want as long as you don't break the getURL method.
 *
 * A title is carried alongside the URL so the results page can show something more
 * readable than a file path. The URL is always populated, which is what the automated
 * tests rely on.
 */
public class Page {
    // The URL the page was located at.
    private URL url;

    // The contents of the page's <title> tag, or an empty string if it had none.
    private String title;

    /**
     * Creates a Page with a given URL.
     * @param url The url of the page.
     */
    public Page(URL url) {
        this.url = url;
        this.title = "";
    }

    /**
     * Creates a Page with a URL and a title.
     * @param url The url of the page.
     * @param title The page's title.
     */
    public Page(URL url, String title) {
        this.url = url;
        this.title = title == null ? "" : title;
    }

    /**
     * Builds a Page from a URL string, returning null if the string is not a usable
     * URL. The index stores URLs as strings, so this is where they are turned back
     * into URL objects.
     *
     * @param url the page's URL as a string
     * @param title the page's title
     * @return the Page, or null if the URL could not be parsed
     */
    public static Page of(String url, String title) {
        try {
            return new Page(new URL(url), title);
        } catch (MalformedURLException e) {
            return null;
        }
    }

    /**
     * @return the URL of the page.
     */
    public URL getURL() { return url; }

    /**
     * @return the page's title, or an empty string if it had none.
     */
    public String getTitle() { return title; }

    /**
     * Two pages are the same page when they came from the same URL. Compared as
     * strings rather than with URL.equals, which resolves host names over the network
     * before comparing.
     */
    @Override
    public boolean equals(Object other) {
        if (this == other) {
            return true;
        }
        if (!(other instanceof Page)) {
            return false;
        }
        Page that = (Page) other;
        if (url == null || that.url == null) {
            return url == that.url;
        }
        return url.toString().equals(that.url.toString());
    }

    @Override
    public int hashCode() {
        return url == null ? 0 : url.toString().hashCode();
    }

    @Override
    public String toString() {
        return url == null ? "(no url)" : url.toString();
    }
}
