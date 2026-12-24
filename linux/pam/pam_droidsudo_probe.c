#define _GNU_SOURCE

#include <security/pam_modules.h>
#include <security/pam_ext.h>

#include <sys/socket.h>
#include <sys/un.h>
#include <sys/stat.h>
#include <sys/time.h>
#include <syslog.h>

#include <unistd.h>
#include <errno.h>
#include <stdio.h>
#include <string.h>
#include <stddef.h>

#define SOCKET_PATH "/run/droidsudo/daemon.sock"
#define MAX_RESPONSE 4096
#define SOCKET_TIMEOUT 2

static int check_daemon(void)
{
    struct stat st;

    /* Verify socket file metadata. */
    if (lstat(SOCKET_PATH, &st) != 0) {
        return -1;
    }

    if (!S_ISSOCK(st.st_mode) ||
        st.st_uid != 0 ||
        st.st_gid != 0 ||
        (st.st_mode & 0777) != 0600) {
        return -1;
    }

    int fd = socket(AF_UNIX, SOCK_STREAM | SOCK_CLOEXEC, 0);

    if (fd < 0) {
        return -1;
    }

    struct timeval timeout = {
        .tv_sec = SOCKET_TIMEOUT,
        .tv_usec = 0
    };

    setsockopt(fd, SOL_SOCKET, SO_RCVTIMEO,
               &timeout, sizeof(timeout));

    setsockopt(fd, SOL_SOCKET, SO_SNDTIMEO,
               &timeout, sizeof(timeout));

    struct sockaddr_un addr = {0};

    addr.sun_family = AF_UNIX;
    strncpy(addr.sun_path, SOCKET_PATH,
            sizeof(addr.sun_path) - 1);

    if (connect(fd, (struct sockaddr *)&addr,
                sizeof(addr)) != 0) {
        close(fd);
        return -1;
    }

    const char request[] = "{\"action\":\"ping\"}\n";
    size_t sent = 0;
    size_t request_len = sizeof(request) - 1;

    while (sent < request_len) {
        ssize_t n = send(fd, request + sent,
                         request_len - sent, MSG_NOSIGNAL);

        if (n <= 0) {
            close(fd);
            return -1;
        }

        sent += (size_t)n;
    }

    char response[MAX_RESPONSE];
    size_t received = 0;
    int complete = 0;

    while (received < sizeof(response) - 1) {
        ssize_t n = recv(fd, response + received,
                         sizeof(response) - 1 - received, 0);

        if (n <= 0) {
            break;
        }

        for (ssize_t i = 0; i < n; i++) {
            if (response[received + (size_t)i] == '\n') {
                received += (size_t)i + 1;
                complete = 1;
                break;
            }
        }

        if (complete) {
            break;
        }

        received += (size_t)n;
    }

    close(fd);

    if (!complete) {
        return -1;
    }

    response[received] = '\0';

    /* Validate the expected test-only daemon response. */
    if (strstr(response, "\"ok\": true") == NULL ||
        strstr(response, "\"service\": \"DroidSudo Local Daemon\"") == NULL ||
        strstr(response, "\"mode\": \"socket_test_only\"") == NULL ||
        strstr(response, "\"sudo_integration\": false") == NULL) {
        return -1;
    }

    return 0;
}

PAM_EXTERN int pam_sm_authenticate(
    pam_handle_t *pamh,
    int flags,
    int argc,
    const char **argv
)
{
    (void)flags;
    (void)argc;
    (void)argv;

    if (check_daemon() == 0) {
        pam_syslog(pamh, LOG_INFO,
                   "DroidSudo probe: daemon communication successful");
    } else {
        pam_syslog(pamh, LOG_WARNING,
                   "DroidSudo probe: daemon unavailable or invalid response");
    }

    /*
     * PROBE ONLY:
     * Never approve or deny authentication.
     */
    return PAM_IGNORE;
}

PAM_EXTERN int pam_sm_setcred(
    pam_handle_t *pamh,
    int flags,
    int argc,
    const char **argv
)
{
    (void)pamh;
    (void)flags;
    (void)argc;
    (void)argv;

    return PAM_IGNORE;
}
