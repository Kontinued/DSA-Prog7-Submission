package assignment;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.LinkedList;
import java.util.List;
import java.util.Set;

// A query engine which holds an underlying web index and can answer textual queries with a collection of relevant pages.
public class WebQueryEngine {

    // The index this engine answers from. 
    private WebIndex index;

    // Returns a WebQueryEngine that uses the given Index to constructe answers to queries.
    public static WebQueryEngine fromIndex(WebIndex index) {
        WebQueryEngine engine = new WebQueryEngine();
        engine.index = index;
        return engine;
    }

    // Returns a Collection of URLs (as Strings) of web pages satisfying the query expression.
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

    // Step one: lexing
    // The kinds of token the query language has.
    private enum Kind { WORD, PHRASE, AND, OR, NOT, LEFT, RIGHT }

    // A single token: its kind, and its text when it is a word or a phrase.
    private static class Token {
        final Kind kind;
        final String text;

        Token(Kind kind, String text) {
            this.kind = kind;
            this.text = text;
        }
    }

    // Turns a query string into tokens.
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

    // Step two: parsing

    // A recursive descent parser, with one method per rule of the grammar.
    private static class Parser {
        private final List<Token> tokens;
        private int at;

        Parser(List<Token> tokens) {
            this.tokens = tokens;
            this.at = 0;
        }

        // Whether every token has been consumed.
        boolean finished() {
            return at >= tokens.size();
        }

        private Token peek() {
            return at < tokens.size() ? tokens.get(at) : null;
        }

        private Token next() {
            return at < tokens.size() ? tokens.get(at++) : null;
        }

        // One or more Query' in a row, which are implicitly joined with and. 
        // The sequence stops at the end of the input or at a close paren.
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
                    // Query' -> ! Query'
                    // Negation can apply to any query, not just a single word.
                    Node inner = parseQueryPrime();
                    if (inner == null) {
                        return null;
                    }
                    return new NotNode(inner);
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

        // Splits a phrase's text into words and builds the matching node.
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

    // Step three: the tree, and evaluating it

    // One node of a parsed query.
    private interface Node {
        // Returns the ids of the pages satisfying this part of the query.
        Set<Integer> evaluate(WebIndex index);
    }

    // A single word: the pages it appears on, straight out of the index.
    private static class WordNode implements Node {
        private final String word;

        WordNode(String word) {
            this.word = word;
        }

        public Set<Integer> evaluate(WebIndex index) {
            return index.pagesWith(word);
        }
    }

    // Finds the intersection, the smaller of the two sets and tests membership in the larger.
    private static class AndNode implements Node {
        private final Node left;
        private final Node right;

        AndNode(Node left, Node right) {
            this.left = left;
            this.right = right;
        }

        public Set<Integer> evaluate(WebIndex index) {
            Set<Integer> a = left.evaluate(index);

            // If the left side matches nothing, the intersection is empty.
            if (a.isEmpty()) {
                return a;
            }

            Set<Integer> b = right.evaluate(index);

            // Iterate through the smaller set to reduce the number of lookups.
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

    // Either side.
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

    // Everything except what the inner query matches.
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

    // A run of words appearing next to each other, in order.
    private static class PhraseNode implements Node {
        private final List<String> words;

        PhraseNode(List<String> words) {
            this.words = words;
        }

        public Set<Integer> evaluate(WebIndex index) {
            Set<Integer> found = new HashSet<>();

            // Start from the word that appears on the fewest pages.
            Set<Integer> candidates = index.pagesWith(words.get(0));

            for (int i = 1; i < words.size(); i++) {
                // If any word appears on no pages, the phrase cannot exist.
                if (candidates.isEmpty()) {
                    return found;
                }

                Set<Integer> pages = index.pagesWith(words.get(i));
                if (pages.size() < candidates.size()) {
                    candidates = pages;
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

        // Whether every word of the phrase sits at consecutive positions from here.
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
