/* Checks app/src/main/cpp/link_check.c. Run by scripts/test-native.sh. */
#include <stdbool.h>
#include <stdio.h>

bool tvm_video_link_allowed(const char *location, unsigned port);

static int failures;

static void expect(const char *url, bool allowed) {
    if (tvm_video_link_allowed(url, 7100) != allowed) {
        fprintf(stderr, "%s should be %s\n", url, allowed ? "allowed" : "refused");
        failures++;
    }
}

int main(void) {
    expect("http://localhost:7100/master.m3u8", true);           /* UxPlay's playlist server */
    expect("https://rr3---sn-abc.googlevideo.com/videoplayback?x=1", true);
    expect("https://example.com:8443/movie.mp4", true);
    expect("HTTPS://Example.COM/movie.mp4", true);
    expect("https://media.example.co.uk/a.m3u8", true);

    expect(NULL, false);
    expect("", false);
    expect("http://localhost:7101/master.m3u8", false);          /* another port on the TV */
    expect("http://localhost:71000/", false);
    expect("http://127.0.0.1:7100/", false);
    expect("http://example.com/movie.mp4", false);              /* plain HTTP */
    expect("https://192.168.1.1/admin", false);                 /* the home network */
    expect("https://10.0.0.1:443/", false);
    expect("https://0x7f.1/", false);                          /* 127.0.0.1 in hex */
    expect("https://0x7f000001/", false);
    expect("https://router/", false);                          /* one label: a local name */
    expect("https://example.com./", false);
    expect("https://.com/", false);
    expect("https://2130706433/", false);                       /* 127.0.0.1 as one number */
    expect("https://[::1]/", false);
    expect("https://[fe80::1]/", false);
    expect("https://localhost/", false);
    expect("https://LOCALHOST:8443/", false);
    expect("https://tv.localhost/", false);
    expect("https://user@example.com/", false);
    expect("https://example.com@192.168.1.1/", false);
    expect("https://example.com:/", false);
    expect("https://example.com:80x/", false);
    expect("https:///path", false);
    expect("https://exa mple.com/", false);
    expect("file:///sdcard/x.mp4", false);
    expect("rtsp://example.com/x", false);

    if (failures) return 1;
    printf("video link check OK\n");
    return 0;
}
