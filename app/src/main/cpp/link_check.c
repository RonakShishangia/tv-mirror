/*
 * TV Mirror: which video links the TV may fetch. GPL-3.0, like the rest of TV Mirror.
 *
 * Only a device the receiver let in can send one (patches/uxplay-video-admit.patch). Allowed: UxPlay's own
 * playlist server on this TV (the YouTube app's videos), and HTTPS addresses by name (Safari's AirPlay button).
 * Refused: other ports or plain HTTP, and HTTPS to an IP address, localhost or with a user name, so a sender
 * can't point the TV at devices on the home network. Plain HTTP inside a playlist is refused by the app's
 * network security config (cleartext only to localhost). Tested by tests/native/link_check_test.c.
 */
#include <stdbool.h>
#include <stdio.h>
#include <string.h>
#include <strings.h>

static bool https_host_allowed(const char *host) {
    size_t n = strcspn(host, "/?#");                       /* the authority: host and maybe a port */
    if (n == 0 || n > 253 || memchr(host, '@', n) || host[0] == '[') return false;
    size_t name = strcspn(host, ":/?#");
    bool digits_and_dots = true;
    for (size_t i = 0; i < name; i++) {
        char c = host[i];
        if (!(c >= '0' && c <= '9') && c != '.') digits_and_dots = false;
        if (!((c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z') || (c >= '0' && c <= '9') || c == '-' || c == '.'))
            return false;
    }
    if (name == 0 || digits_and_dots) return false;         /* no name, or an IPv4 address */
    /* A public name: at least one dot, and a top-level label of letters (this also refuses IPv4 written in hex,
     * such as 0x7f.1). A name on the home network can still resolve, but would need a certificate the TV trusts. */
    const char *dot = NULL;
    for (size_t i = 0; i < name; i++) if (host[i] == '.') dot = host + i;
    if (!dot || dot == host || (size_t) (dot - host) == name - 1) return false;
    for (const char *c = dot + 1; c < host + name; c++)
        if (!((*c >= 'a' && *c <= 'z') || (*c >= 'A' && *c <= 'Z'))) return false;
    if (name == 9 && !strncasecmp(host, "localhost", 9)) return false;
    if (name > 10 && !strncasecmp(host + name - 10, ".localhost", 10)) return false;
    if (host[name] == ':') {                                /* a port: digits only */
        size_t digits = strspn(host + name + 1, "0123456789");
        if (digits == 0 || name + 1 + digits != n) return false;
    }
    return true;
}

bool tvm_video_link_allowed(const char *location, unsigned port) {
    if (!location) return false;
    char local[40];
    snprintf(local, sizeof(local), "http://localhost:%u/", port);
    if (!strncmp(location, local, strlen(local))) return true;
    return !strncasecmp(location, "https://", 8) && https_host_allowed(location + 8);
}
