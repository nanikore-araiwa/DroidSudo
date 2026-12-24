#define _GNU_SOURCE

#include <sudo_plugin.h>
#include <syslog.h>
#include <stddef.h>
#include <string.h>
#include <stdio.h>

static char saved_uid[32];
static char saved_euid[32];
static char saved_gid[32];
static char saved_egid[32];
static char saved_cwd[4096];

static const char *
lookup_value(char * const entries[], const char *key)
{
    size_t key_len = strlen(key);

    if (entries == NULL)
        return NULL;

    for (size_t i = 0; entries[i] != NULL; i++) {
        if (strncmp(entries[i], key, key_len) == 0 &&
            entries[i][key_len] == '=')
            return entries[i] + key_len + 1;
    }

    return NULL;
}

static void
copy_value(char *destination, size_t size,
    char * const entries[], const char *key)
{
    const char *value = lookup_value(entries, key);

    if (value == NULL) {
        destination[0] = '\0';
        return;
    }

    snprintf(destination, size, "%s", value);
}

static int
probe_open(
    unsigned int version,
    sudo_conv_t conversation,
    sudo_printf_t plugin_printf,
    char * const settings[],
    char * const user_info[],
    int submit_optind,
    char * const submit_argv[],
    char * const submit_envp[],
    char * const plugin_options[],
    const char **errstr
)
{
    (void)conversation;
    (void)plugin_printf;
    (void)settings;
    (void)submit_optind;
    (void)submit_argv;
    (void)submit_envp;
    (void)plugin_options;
    (void)errstr;

    copy_value(saved_uid, sizeof(saved_uid), user_info, "uid");
    copy_value(saved_euid, sizeof(saved_euid), user_info, "euid");
    copy_value(saved_gid, sizeof(saved_gid), user_info, "gid");
    copy_value(saved_egid, sizeof(saved_egid), user_info, "egid");
    copy_value(saved_cwd, sizeof(saved_cwd), user_info, "cwd");

    syslog(LOG_INFO,
        "DroidSudo probe: open API=%u.%u uid=%s euid=%s gid=%s egid=%s cwd=%s",
        SUDO_API_VERSION_GET_MAJOR(version),
        SUDO_API_VERSION_GET_MINOR(version),
        saved_uid, saved_euid, saved_gid, saved_egid,
        saved_cwd);

    return 1;
}

static void
probe_close(void)
{
    saved_uid[0] = '\0';
    saved_euid[0] = '\0';
    saved_gid[0] = '\0';
    saved_egid[0] = '\0';
    saved_cwd[0] = '\0';

    syslog(LOG_INFO, "DroidSudo probe: close");
}

static int
probe_check(
    char * const command_info[],
    char * const run_argv[],
    char * const run_envp[],
    const char **errstr
)
{
    (void)run_envp;
    (void)errstr;

    size_t argc = 0;

    if (run_argv != NULL) {
        while (run_argv[argc] != NULL)
            argc++;
    }

    const char *command = lookup_value(command_info, "command");
    const char *cwd = lookup_value(command_info, "cwd");
    const char *chroot = lookup_value(command_info, "chroot");
    const char *runas_uid = lookup_value(command_info, "runas_uid");
    const char *runas_gid = lookup_value(command_info, "runas_gid");
    const char *execfd = lookup_value(command_info, "execfd");

    syslog(LOG_INFO,
        "DroidSudo probe: check command=%s cwd=%s chroot=%s "
        "uid=%s euid=%s gid=%s egid=%s runas_uid=%s runas_gid=%s "
        "execfd=%s argc=%zu",
        command ? command : "(absent)",
        cwd ? cwd : "(absent)",
        chroot ? chroot : "(absent)",
        saved_uid[0] ? saved_uid : "(absent)",
        saved_euid[0] ? saved_euid : "(absent)",
        saved_gid[0] ? saved_gid : "(absent)",
        saved_egid[0] ? saved_egid : "(absent)",
        runas_uid ? runas_uid : "(absent)",
        runas_gid ? runas_gid : "(absent)",
        execfd ? execfd : "(absent)",
        argc);

    return 1;
}

static int
probe_show_version(int verbose)
{
    (void)verbose;
    return 1;
}

struct approval_plugin droidsudo_approval_probe = {
    .type = SUDO_APPROVAL_PLUGIN,
    .version = SUDO_API_VERSION,
    .open = probe_open,
    .close = probe_close,
    .check = probe_check,
    .show_version = probe_show_version
};
