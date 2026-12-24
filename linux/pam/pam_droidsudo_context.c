#define _GNU_SOURCE

#include <security/pam_modules.h>
#include <security/pam_ext.h>

#include <sys/types.h>
#include <sys/stat.h>
#include <syslog.h>

#include <unistd.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <stdint.h>
#include <inttypes.h>
#include <limits.h>
#include <openssl/evp.h>

static unsigned long long get_process_starttime(pid_t pid)
{
    char path[64];
    char buffer[4096];

    snprintf(path, sizeof(path), "/proc/%ld/stat", (long)pid);

    FILE *file = fopen(path, "r");
    if (!file)
        return 0;

    if (!fgets(buffer, sizeof(buffer), file)) {
        fclose(file);
        return 0;
    }

    fclose(file);

    /*
     * Field 2 (comm) berada di dalam tanda kurung
     * dan dapat mengandung spasi.
     */
    char *end = strrchr(buffer, ')');
    if (!end || end[1] != ' ')
        return 0;

    char *saveptr = NULL;
    char *token = strtok_r(end + 2, " ", &saveptr);

    /*
     * Token pertama setelah comm adalah field 3 (state).
     * starttime adalah field 22.
     */
    for (int field = 3; token && field < 22; field++) {
        token = strtok_r(NULL, " ", &saveptr);
    }

    if (!token)
        return 0;

    char *parse_end = NULL;
    unsigned long long value = strtoull(token, &parse_end, 10);

    if (!parse_end || *parse_end != '\0')
        return 0;

    return value;
}


static int digest_field(EVP_MD_CTX *ctx, const void *data, uint64_t len)
{
    unsigned char encoded[8];

    for (int i = 0; i < 8; i++)
        encoded[7 - i] = (unsigned char)(len >> (i * 8));

    return EVP_DigestUpdate(ctx, encoded, sizeof(encoded)) == 1 &&
           EVP_DigestUpdate(ctx, data, (size_t)len) == 1;
}

static int digest_number(EVP_MD_CTX *ctx, uint64_t value)
{
    unsigned char encoded[8];

    for (int i = 0; i < 8; i++)
        encoded[7 - i] = (unsigned char)(value >> (i * 8));

    return digest_field(ctx, encoded, sizeof(encoded));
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

    static const char *env_names[] = {
        "SUDO_COMMAND",
        "SUDO_USER",
        "SUDO_UID",
        "SUDO_GID"
    };

    for (size_t i = 0; i < sizeof(env_names) / sizeof(env_names[0]); i++) {
        const char *value = pam_getenv(pamh, env_names[i]);

        pam_syslog(
            pamh,
            LOG_INFO,
            "DroidSudo PAM environment: %s=%s length=%zu",
            env_names[i],
            value ? "present" : "absent",
            value ? strlen(value) : 0
        );
    }

    const void *item = NULL;

    const char *service = "(unavailable)";
    const char *user = "(unavailable)";
    const char *ruser = "(unavailable)";
    const char *tty = "(unavailable)";

    if (pam_get_item(pamh, PAM_SERVICE, &item) == PAM_SUCCESS && item)
        service = item;

    if (pam_get_item(pamh, PAM_USER, &item) == PAM_SUCCESS && item)
        user = item;

    if (pam_get_item(pamh, PAM_RUSER, &item) == PAM_SUCCESS && item)
        ruser = item;

    if (pam_get_item(pamh, PAM_TTY, &item) == PAM_SUCCESS && item)
        tty = item;

    pid_t pid = getpid();
    pid_t ppid = getppid();
    uid_t uid = getuid();
    gid_t gid = getgid();

    unsigned long long starttime = get_process_starttime(pid);
    unsigned long long parent_starttime = get_process_starttime(ppid);

    char parent_exe_path[PATH_MAX] = "(unavailable)";
    char parent_proc_path[64];

    snprintf(parent_proc_path, sizeof(parent_proc_path),
             "/proc/%ld/exe", (long)ppid);

    ssize_t parent_exe_len = readlink(
        parent_proc_path, parent_exe_path,
        sizeof(parent_exe_path) - 1
    );

    if (parent_exe_len >= 0)
        parent_exe_path[parent_exe_len] = '\0';



    FILE *cmdline_file = fopen("/proc/self/cmdline", "rb");

    if (cmdline_file) {
        enum { CMDLINE_MAX = 4096 };

        unsigned char cmdline[CMDLINE_MAX];
        size_t n = fread(cmdline, 1, sizeof(cmdline), cmdline_file);

        int read_error = ferror(cmdline_file);
        int extra_data = 0;

        if (!read_error && n == sizeof(cmdline)) {
            int extra = fgetc(cmdline_file);

            if (extra != EOF)
                extra_data = 1;
            else if (ferror(cmdline_file))
                read_error = 1;
        }

        fclose(cmdline_file);

        int valid = !read_error &&
                    !extra_data &&
                    n > 0 &&
                    cmdline[n - 1] == '\0';

        int arg_count = 0;

        if (valid) {
            size_t offset = 0;

            while (offset < n) {
                unsigned char *end = memchr(
                    cmdline + offset, '\0', n - offset
                );

                if (!end) {
                    valid = 0;
                    break;
                }

                size_t len = (size_t)(end - (cmdline + offset));

                if (len == 0) {
                    valid = 0;
                    break;
                }

                arg_count++;
                offset += len + 1;
            }
        }

        EVP_MD_CTX *ctx = EVP_MD_CTX_new();
        unsigned char digest[EVP_MAX_MD_SIZE];
        unsigned int digest_len = 0;
        int hash_ok = 0;

        static const char domain[] = "DroidSudoRequest-v1";

        if (valid && ctx &&
            EVP_DigestInit_ex(ctx, EVP_sha256(), NULL) == 1 &&
            digest_field(ctx, domain, sizeof(domain) - 1) &&
            digest_field(ctx, cmdline, n) &&
            digest_number(ctx, (uint64_t)uid) &&
            digest_number(ctx, (uint64_t)gid) &&
            digest_number(ctx, (uint64_t)pid) &&
            digest_number(ctx, (uint64_t)starttime) &&
            digest_field(ctx, tty, strlen(tty)) &&
            EVP_DigestFinal_ex(ctx, digest, &digest_len) == 1 &&
            digest_len == 32) {
            hash_ok = 1;
        }

        if (hash_ok) {
            char hex[65];

            for (unsigned int i = 0; i < digest_len; i++)
                snprintf(hex + (i * 2), 3, "%02x", digest[i]);

            pam_syslog(
                pamh,
                LOG_INFO,
                "DroidSudo request fingerprint: sha256=%s argc=%d version=1",
                hex,
                arg_count
            );
        } else {
            pam_syslog(
                pamh,
                LOG_WARNING,
                "DroidSudo request fingerprint: unavailable valid=%d truncated=%d read_error=%d",
                valid,
                extra_data,
                read_error
            );
        }

        EVP_MD_CTX_free(ctx);
    } else {
        pam_syslog(
            pamh,
            LOG_WARNING,
            "DroidSudo request fingerprint: cannot read cmdline"
        );
    }

    struct stat exe_st;
    char exe_path[PATH_MAX] = "(unavailable)";

    ssize_t exe_len = readlink(
        "/proc/self/exe",
        exe_path,
        sizeof(exe_path) - 1
    );

    if (exe_len >= 0)
        exe_path[exe_len] = '\0';

    if (stat("/proc/self/exe", &exe_st) == 0) {
        pam_syslog(
            pamh,
            LOG_INFO,
            "DroidSudo context: service=%s user=%s ruser=%s tty=%s "
            "pid=%ld ppid=%ld parent_starttime=%llu parent_exe=%s "
            "uid=%ld gid=%ld starttime=%llu "
            "exe=%s exe_owner=%ld exe_mode=%o",
            service,
            user,
            ruser,
            tty,
            (long)pid,
            (long)ppid,
            parent_starttime,
            parent_exe_path,
            (long)uid,
            (long)gid,
            starttime,
            exe_path,
            (long)exe_st.st_uid,
            (unsigned int)(exe_st.st_mode & 07777)
        );
    } else {
        pam_syslog(
            pamh,
            LOG_INFO,
            "DroidSudo context: service=%s user=%s ruser=%s tty=%s "
            "pid=%ld ppid=%ld parent_starttime=%llu parent_exe=%s "
            "uid=%ld gid=%ld starttime=%llu exe=%s",
            service,
            user,
            ruser,
            tty,
            (long)pid,
            (long)ppid,
            parent_starttime,
            parent_exe_path,
            (long)uid,
            (long)gid,
            starttime,
            exe_path
        );
    }

    /*
     * Diagnostic only. Never grants or denies authentication.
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
