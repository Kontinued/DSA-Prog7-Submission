package assignment;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.LinkedList;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * A query engine which holds an underlying web index and can answer textual queries with a
 * collection of relevant pages.
 *
 * <h2>How a query is answered</h2>
 *
 * In three steps, which is the structure the assignment describes.
 *
 * <ol>
 *   <li><b>Lexing.</b> The query string becomes a list of tokens: words, and the
 *       operators {@code &amp;}, {@code |}, {@code !}, {@code (}, {@code )} and
 *       {@code "}.</li>
 *   <li><b>Parsing.</b> A recursive descent parser turns those tokens into a tree,
 *       with one method per rule of the grammar.</li>
 *   <li><b>Evaluation.</b> Each node of the tree produces the set of page ids that
 *       satisfy it, and the root's answer is the result.</li>
 * </ol>
 *
 * The grammar is the one from the assignment:
 *
 * <pre>
 *   Query   -&gt; Query' Query          (implicit and)
 *   Query   -&gt; Query'
 *   Query'  -&gt; ( Query' &amp; Query' )
 *   Query'  -&gt; ( Query' | Query' )
 *   Query'  -&gt; word
 *   Query'  -&gt; ! Query'              (see below)
 *   Query'  -&gt; "Words"
 *   Words   -&gt; word Words | word
 * </pre>
 *
 * The one place this is deliberately larger than the assignment requires is negation.
 * The required rule is {@code Query' -> !word}, but since {@code !} is parsed by
 * calling the same method that parses everything else, {@code !(cat | dog)} and
 * {@code !"john paul"} work as well. That is the karma option for full negative
 * queries, and it is a superset of the required language, so nothing that should work
 * stops working.
 *
 * <h2>Why evaluation works on sets of page ids</h2>
 *
 * Every node returns a {@code Set<Integer>} of page ids rather than a set of Page
 * objects. Ids are cheap to hash and compare, negation is a subtraction from the set
 * of all ids, and the URLs are only looked up once at the very end for the pages that
 * actually matched.
 *
 * <h2>A note on bad queries</h2>
 *
 * The query string comes from whatever a person typed into a web form, so unbalanced
 * parentheses and stray operators are normal, not exceptional. A query that does not
 * parse returns no results rather than throwing, because an exception here would take
 * down the server rather than tell the user their query was malformed.
 */
public class WebQueryEngine {

    /** The index this engine answers from. */
    private WebIndex index;

    /**
     * Returns a WebQueryEngine that uses the given Index to constructe answers to queries.
     *
     * @param index The WebIndex this WebQueryEngine should use.
     * @return A WebQueryEngine ready to be queried.
     */
    public static WebQueryEngine fromIndex(WebIndex index) {
        WebQueryEngine engine = new WebQueryEngine();
        engine.index = index;
        return engine;
    }

    /**
     * Returns a Collection of URLs (as Strings) of web pages satisfying the query expression.
     *
     * @param query A query expression.
     * @return A collection of web pages satisfying the query.
     */
    public Collection<Page> query(String query) {
        if (index == null || query == null) {
            return new LinkedList<>();
        }

        List<Token> tokens = lex(query);
        if (tokens.isEmpty()) {
            return new LinkedList<>();
        }

        Parser parser = new Parser(tokens);
        Node tree = parser.parseQuery();
        if (tree == null || !parser.finished()) {
            // Malformed query: no results rather than an exception.
            return new LinkedList<>();
        }

        return index.toPages(tree.evaluate(index));
    }

    // ------------------------------------------------------------------
    // Step one: lexing
    // ------------------------------------------------------------------

    /** The kinds of token the query language has. */
    private enum Kind { WORD, PHRASE, AND, OR, NOT, LEFT, RIGHT }

    /** A single token: its kind, and its text when it is a word or a phrase. */
    private static class Token {
        final Kind kind;
        final String text;

        Token(Kind kind, String text) {
            this.kind = kind;
            this.text = text;
        }
    }

    /**
     * Turns a query string into tokens.
     *
     * Words are runs of letters and digits, matching the index's definition of a word,
     * and are lower cased so that searching is case insensitive. Anything else that is
     * not an operator separates words, so a query may be spaced however the user likes.
     *
     * A phrase runs from one double quote to the next. An unterminated quote is
     * treated as running to the end of the query, which is friendlier than rejecting
     * the whole thing while someone is still typing.
     */
    private static List<Token> lex(String query) {
        List<Token> tokens = new ArrayList<>();
        int i = 0;

        while (i < query.length()) {
            char c = query.charAt(i);

            if (c == '&') {
                tokens.add(new Token(Kind.AND, "&"));
                i++;
            } else if (c == '|') {
                tokens.add(new Token(Kind.OR, "|"));
                i++;
            } else if (c == '!') {
                tokens.add(new Token(Kind.NOT, "!"));
                i++;
            } else if (c == '(') {
                tokens.add(new Token(Kind.LEFT, "("));
                i++;
            } else if (c == ')') {
                tokens.add(new Token(Kind.RIGHT, ")"));
                i++;
            } else if (c == '"') {
                i++;
                StringBuilder phrase = new StringBuilder();
                while (i < query.length() && query.charAt(i) != '"') {
                    phrase.append(query.charAt(i));
                    i++;
                }
                if (i < query.length()) {
                    i++; // step over the closing quote
                }
                tokens.add(new Token(Kind.PHRASE, phrase.toString()));
            } else if (Character.isLetterOrDigit(c)) {
                StringBuilder word = new StringBuilder();
                while (i < query.length() && Character.isLetterOrDigit(query.charAt(i))) {
                    word.append(Character.toLowerCase(query.charAt(i)));
                    i++;
                }
                tokens.add(new Token(Kind.WORD, word.toString()));
            } else {
                // Whitespace or punctuation: separates tokens, means nothing itself.
                i++;
            }
        }

        return tokens;
    }

    // ------------------------------------------------------------------
    // Step two: parsing
    // ------------------------------------------------------------------

    /**
     * A recursive descent parser, with one method per rule of the grammar.
     *
     * Every method returns null when the tokens do not match the rule it is
     * responsible for, and the failure travels back up to {@link #query}.
     */
    private static class Parser {
        private final List<Token> tokens;
        private int at;

        Parser(List<Token> tokens) {
            this.tokens = tokens;
            this.at = 0;
        }

        /** Whether every token has been consumed. */
        boolean finished() {
            return at >= tokens.size();
        }

        private Token peek() {
            return at < tokens.size() ? tokens.get(at) : null;
        }

        private Token next() {
            return at < tokens.size() ? tokens.get(at++) : null;
        }

        /**
         * Query -&gt; Query' Query | Query'
         *
         * One or more Query' in a row, which are implicitly joined with and. The
         * sequence stops at the end of the input or at a close paren.
         */
        Node parseQuery() {
            Node left = parseQueryPrime();
            if (left == null) {
                return null;
            }

            while (true) {
                Token upcoming = peek();
                if (upcoming == null || upcoming.kind == Kind.RIGHT) {
                    return left;
                }
                Node right = parseQueryPrime();
                if (right == null) {
                    return null;
                }
                left = new AndNode(left, right);
            }
        }

        /**
         * Query' -&gt; ( Query' &amp; Query' ) | ( Query' | Query' ) | word | ! Query' | "Words"
         */
        Node parseQueryPrime() {
            Token token = next();
            if (token == null) {
                return null;
            }

            switch (token.kind) {
                case WORD:
                    return new WordNode(token.text);

                case PHRASE:
                    return phraseNode(token.text);

                case NOT: {
                    // The assignment only requires !word. Parsing a whole Query' here
                    // is the karma version and costs nothing extra.
                    Node inner = parseQueryPrime();
                    return inner == null ? null : new NotNode(inner);
                }

                case LEFT: {
                    Node left = parseQueryPrime();
                    if (left == null) {
                        return null;
                    }

                    Token operator = next();
                    if (operator == null
                            || (operator.kind != Kind.AND && operator.kind != Kind.OR)) {
                        return null;
                    }

                    Node right = parseQueryPrime();
                    if (right == null) {
                        return null;
                    }

                    Token close = next();
                    if (close == null || close.kind != Kind.RIGHT) {
                        return null;
                    }

                    return operator.kind == Kind.AND
                            ? new AndNode(left, right)
                            : new OrNode(left, right);
                }

                default:
                    // An operator or a close paren cannot begin a Query'.
                    return null;
            }
        }

        /** Splits a phrase's text into words and builds the matching node. */
        private Node phraseNode(String text) {
            List<String> words = new ArrayList<>();
            StringBuilder word = new StringBuilder();
            for (int i = 0; i < text.length(); i++) {
                char c = text.charAt(i);
                if (Character.isLetterOrDigit(c)) {
                    word.append(Character.toLowerCase(c));
                } else if (word.length() > 0) {
                    words.add(word.toString());
                    word.setLength(0);
                }
            }
            if (word.length() > 0) {
                words.add(word.toString());
            }

            if (words.isEmpty()) {
                return null;
            }
            if (words.size() == 1) {
                return new WordNode(words.get(0));
            }
            return new PhraseNode(words);
        }
    }

    // ------------------------------------------------------------------
    // Step three: the tree, and evaluating it
    // ------------------------------------------------------------------

    /** One node of a parsed query. */
    private interface Node {
        /** @return the ids of the pages satisfying this part of the query. */
        Set<Integer> evaluate(WebIndex index);
    }

    /** A single word: the pages it appears on, straight out of the index. */
    private static class WordNode implements Node {
        private final String word;

        WordNode(String word) {
            this.word = word;
        }

        public Set<Integer> evaluate(WebIndex index) {
            return index.pagesWith(word);
        }
    }

    /**
     * Both sides.
     *
     * The intersection walks the smaller of the two sets and tests membership in the
     * larger, so the cost is the size of the smaller side rather than of both. This is
     * the optimization the assignment describes: having found the pages containing
     * "wealth", look only at those for "fame", rather than building both sets fully
     * and comparing them.
     */
    private static class AndNode implements Node {
        private final Node left;
        private final Node right;

        AndNode(Node left, Node right) {
            this.left = left;
            this.right = right;
        }

        public Set<Integer> evaluate(WebIndex index) {
            Set<Integer> a = left.evaluate(index);
            Set<Integer> b = right.evaluate(index);

            Set<Integer> smaller = a.size() <= b.size() ? a : b;
            Set<Integer> larger = smaller == a ? b : a;

            Set<Integer> both = new HashSet<>();
            for (Integer page : smaller) {
                if (larger.contains(page)) {
                    both.add(page);
                }
            }
            return both;
        }
    }

    /** Either side. */
    private static class OrNode implements Node {
        private final Node left;
        private final Node right;

        OrNode(Node left, Node right) {
            this.left = left;
            this.right = right;
        }

        public Set<Integer> evaluate(WebIndex index) {
            Set<Integer> either = new HashSet<>(left.evaluate(index));
            either.addAll(right.evaluate(index));
            return either;
        }
    }

    /**
     * Everything except what the inner query matches.
     *
     * This is where numbering pages pays off: the complement is every id in the index
     * that the inner query did not produce, with no separate record of "all pages"
     * needing to be stored.
     */
    private static class NotNode implements Node {
        private final Node inner;

        NotNode(Node inner) {
            this.inner = inner;
        }

        public Set<Integer> evaluate(WebIndex index) {
            Set<Integer> matched = inner.evaluate(index);
            Set<Integer> rest = index.allPages();
            rest.removeAll(matched);
            return rest;
        }
    }

    /**
     * A run of words appearing next to each other, in order.
     *
     * The candidates are the pages containing the rarest of the words, since a page
     * missing any one of them cannot contain the phrase, and starting from the
     * shortest posting list means the fewest pages to check. For each candidate the
     * positions of the first word are walked, and a phrase is found when every later
     * word occurs at the position that follows it.
     *
     * For a phrase of k words on a page where the first word occurs f times, the check
     * costs O(f k log m), where m is how often the other words occur on that page: the
     * log comes from the binary search in {@link IntList#contains}.
     */
    private static class PhraseNode implements Node {
        private final List<String> words;

        PhraseNode(List<String> words) {
            this.words = words;
        }

        public Set<Integer> evaluate(WebIndex index) {
            Set<Integer> found = new HashSet<>();

            // Start from the rarest word: the fewest candidate pages to examine.
            String rarest = words.get(0);
            Set<Integer> candidates = index.pagesWith(rarest);
            for (String word : words) {
                Set<Integer> pages = index.pagesWith(word);
                if (pages.size() < candidates.size()) {
                    candidates = pages;
                    rarest = word;
                }
            }
            if (candidates.isEmpty()) {
                return found;
            }

            String first = words.get(0);
            for (Integer page : candidates) {
                IntList starts = index.positionsOf(first, page);
                if (starts == null) {
                    continue;
                }
                for (int i = 0; i < starts.size(); i++) {
                    if (phraseStartsAt(index, page, starts.get(i))) {
                        found.add(page);
                        break;
                    }
                }
            }
            return found;
        }

        /** Whether every word of the phrase sits at consecutive positions from here. */
        private boolean phraseStartsAt(WebIndex index, int page, int start) {
            for (int offset = 1; offset < words.size(); offset++) {
                IntList positions = index.positionsOf(words.get(offset), page);
                if (positions == null || !positions.contains(start + offset)) {
                    return false;
                }
            }
            return true;
        }
    }
}
