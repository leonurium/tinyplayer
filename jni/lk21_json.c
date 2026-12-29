#include <ctype.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>

#include "lk21_json.h"

static char *dup_range(const char *s, size_t len) {
    char *v = malloc(len + 1);
    if (!v) return NULL;
    memcpy(v, s, len);
    v[len] = 0;
    return v;
}

static const char *find_key(const char *src, const char *key) {
    size_t kl = strlen(key);
    if (!src) return NULL;
    for (const char *p = src; *p; p++) {
        if (*p != '"' || strncmp(p + 1, key, kl) != 0 || p[1 + kl] != '"') continue;
        const char *v = p + 2 + kl;
        while (*v == ' ' || *v == '\t' || *v == '\n' || *v == '\r') v++;
        if (*v++ != ':') continue;
        while (*v == ' ' || *v == '\t' || *v == '\n' || *v == '\r') v++;
        return v;
    }
    return NULL;
}

char *json_str(const char *src, const char *key) {
    const char *v = find_key(src, key);
    if (!v || (*v != '"' && *v != '\'')) return NULL;
    char quote = *v++;
    size_t cap = 64, n = 0;
    char *out = malloc(cap);
    if (!out) return NULL;
    while (*v && *v != quote) {
        char c = *v++;
        if (c == '\\' && *v) {
            char e = *v++;
            if (e == 'n') c = '\n';
            else if (e == 't') c = '\t';
            else if (e == 'r') c = '\r';
            else c = e; // \" \\ \/ and \uXXXX (keep ASCII payload as-is)
        }
        if (n + 2 > cap) {
            cap *= 2;
            char *g = realloc(out, cap);
            if (!g) return free(out), NULL;
            out = g;
        }
        out[n++] = c;
    }
    out[n] = 0;
    return out;
}

int json_num(const char *src, const char *key, double *out_val) {
    const char *v = find_key(src, key);
    if (!v || !(*v == '-' || isdigit((unsigned char)*v))) return 0;
    char *end = NULL;
    double d = strtod(v, &end);
    if (end == v) return 0;
    *out_val = d;
    return 1;
}

static const char *ENT[] = {"&amp;", "&quot;", "&lt;", "&gt;", "&apos;", "&nbsp;",
                            "&#39;", "&#039;", "&#x27;", "&#8217;", "&#8211;",
                            "&#8212;", "&#8220;", "&#8221;", "&#038;", "&#160;"};
static const char *REP[] = {"&", "\"", "<", ">", "'", " ",
                            "'", "'", "'", "'", "-",
                            "--", "\"", "\"", "&", " "};

char *html_decode(const char *src) {
    if (!src) return NULL;
    size_t cap = strlen(src) + 1, n = 0;
    char *out = malloc(cap);
    if (!out) return NULL;
    for (const char *p = src; *p; p++) {
        const char *r = NULL;
        if (*p == '&') {
            for (size_t k = 0; k < sizeof(ENT) / sizeof(ENT[0]); k++) {
                size_t el = strlen(ENT[k]);
                if (strncmp(p, ENT[k], el) == 0) { r = REP[k]; p += el - 1; break; }
            }
        }
        if (!r) r = p;
        size_t rn = r == p ? 1 : strlen(r);
        if (n + rn + 1 > cap) {
            cap = (n + rn + 1) * 2;
            char *g = realloc(out, cap);
            if (!g) return free(out), NULL;
            out = g;
        }
        memcpy(out + n, r, rn);
        n += rn;
    }
    out[n] = 0;
    return out;
}

static char *attr_in(const char *tag, const char *end, const char *name) {
    size_t nl = strlen(name);
    for (const char *p = tag; p < end && (p = strstr(p, name)) != NULL && p < end; p += nl) {
        int boundary = (p == tag || p[-1] == ' ' || p[-1] == '\t' || p[-1] == '\n' || p[-1] == '\r');
        if (!boundary || p + nl >= end || p[nl] != '=') continue;
        char q = p[nl + 1];
        if (q != '"' && q != '\'') continue;
        const char *s = p + nl + 2;
        const char *e = s < end ? memchr(s, q, (size_t)(end - s)) : NULL;
        if (!e) return NULL;
        return dup_range(s, (size_t)(e - s));
    }
    return NULL;
}

char *attr(const char *tag, const char *name) {
    // Search inside real tags only (never body text) — a bare "src=" in copy
    // would otherwise beat the attribute we want.
    const char *p = tag;
    while (p && (p = strchr(p, '<')) != NULL) {
        const char *gt = strchr(p, '>');
        if (!gt) break;
        char *v = attr_in(p, gt, name);
        if (v) return v;
        p = gt + 1;
    }
    return NULL;
}

char *strip_tags(const char *html) {
    if (!html) return NULL;
    size_t cap = strlen(html) + 1, n = 0;
    char *out = malloc(cap);
    if (!out) return NULL;
    int in = 0, space = 1;
    for (const char *p = html; *p; p++) {
        if (*p == '<') { in = 1; continue; }
        if (*p == '>') { in = 0; continue; }
        if (in) continue;
        if (*p == ' ' || *p == '\t' || *p == '\n' || *p == '\r') {
            if (!space) { out[n++] = ' '; space = 1; }
        } else {
            out[n++] = *p;
            space = 0;
        }
    }
    while (n > 0 && out[n - 1] == ' ') n--;
    out[n] = 0;
    return out;
}

static const char *find_tag(const char *from, const char *open, size_t ol) {
    for (const char *p = from; (p = strstr(p, open)) != NULL; p += 1) {
        char next = p[ol];
        // "<img" must not match "<image", while "<picture" / "<span" must
        // still match their attribute-bearing forms ("<span class=…").
        if (next == ' ' || next == '>' || next == '\t' || next == '\n' || next == '\r') return p;
    }
    return NULL;
}

char *element(const char *html, const char *tagName, const char *needle) {
    if (!html || !tagName) return NULL;
    char open[64], close[96];
    snprintf(open, sizeof(open), "<%s", tagName);
    snprintf(close, sizeof(close), "</%s>", tagName);
    size_t ol = strlen(open);
    for (const char *p = html; (p = find_tag(p, open, ol)) != NULL; p++) {
        const char *gt = strchr(p, '>');
        if (!gt) return NULL;
        const char *e = strstr(gt, close);
        if (!e) return NULL;
        size_t span = (size_t)(e + strlen(close) - p);
        if (needle && needle[0]) {
            char *whole = dup_range(p, span);
            if (!whole) return NULL;
            int hit = strstr(whole, needle) != NULL;
            free(whole);
            if (!hit) { p = e; continue; }
        }
        return dup_range(p, span);
    }
    return NULL;
}

// First <tag ...> opening-tag markup (void elements like <img> have no
// closing tag, so element() cannot be used on them).
char *element_open(const char *html, const char *tagName) {
    if (!html || !tagName) return NULL;
    char open[64];
    snprintf(open, sizeof(open), "<%s", tagName);
    const char *p = find_tag(html, open, strlen(open));
    if (!p) return NULL;
    const char *gt = strchr(p, '>');
    if (!gt) return NULL;
    return dup_range(p, (size_t)(gt - p + 1));
}

char **articles(const char *html, int *count) {
    *count = 0;
    if (!html) return NULL;
    int cap = 16, n = 0;
    char **out = malloc((size_t)cap * sizeof(char *));
    if (!out) return NULL;
    const char *p = html;
    while (p && *p) {
        const char *s = find_tag(p, "<article", 8);
        if (!s) break;
        const char *e = strstr(s, "</article>");
        if (!e) break;
        e += strlen("</article>");
        if (n == cap) {
            cap *= 2;
            char **g = realloc(out, (size_t)cap * sizeof(char *));
            if (!g) break;
            out = g;
        }
        out[n] = dup_range(s, (size_t)(e - s));
        if (!out[n]) break;
        n++;
        p = e;
    }
    *count = n;
    return out;
}
