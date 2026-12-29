#ifndef TINYPLAYER_JSON_H
#define TINYPLAYER_JSON_H

#include <stddef.h>

char *json_str(const char *src, const char *key);
int json_num(const char *src, const char *key, double *out);
char *html_decode(const char *src);
char *attr(const char *tag, const char *name);
char *strip_tags(const char *html);
char *element(const char *html, const char *tagName, const char *needle);
char *element_open(const char *html, const char *tagName);
char **articles(const char *html, int *count);

#endif
