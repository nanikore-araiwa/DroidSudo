
#define _DEFAULT_SOURCE

#include <security/pam_appl.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <unistd.h>

static int conversation(
    int num_msg,
    const struct pam_message **msg,
    struct pam_response **resp,
    void *appdata_ptr
) {
    (void)appdata_ptr;

    if (num_msg <= 0 || !msg || !resp) {
        return PAM_CONV_ERR;
    }

    struct pam_response *responses =
        calloc((size_t)num_msg, sizeof(*responses));

    if (!responses) {
        return PAM_BUF_ERR;
    }

    for (int i = 0; i < num_msg; i++) {
        if (!msg[i]) {
            goto error;
        }

        if (msg[i]->msg_style == PAM_PROMPT_ECHO_OFF) {
            char *password = getpass(msg[i]->msg);

            if (!password) {
                goto error;
            }

            responses[i].resp = strdup(password);
        } else if (msg[i]->msg_style == PAM_PROMPT_ECHO_ON) {
            char input[256];

            fprintf(stdout, "%s", msg[i]->msg);
            fflush(stdout);

            if (!fgets(input, sizeof(input), stdin)) {
                goto error;
            }

            input[strcspn(input, "\n")] = '\0';
            responses[i].resp = strdup(input);
        } else if (msg[i]->msg_style == PAM_ERROR_MSG) {
            fprintf(stderr, "%s\n", msg[i]->msg);
        } else if (msg[i]->msg_style == PAM_TEXT_INFO) {
            fprintf(stdout, "%s\n", msg[i]->msg);
        } else {
            goto error;
        }

        if ((msg[i]->msg_style == PAM_PROMPT_ECHO_OFF ||
             msg[i]->msg_style == PAM_PROMPT_ECHO_ON) &&
            !responses[i].resp) {
            goto error;
        }
    }

    *resp = responses;
    return PAM_SUCCESS;

error:
    for (int i = 0; i < num_msg; i++) {
        if (responses[i].resp) {
            memset(responses[i].resp, 0,
                   strlen(responses[i].resp));
            free(responses[i].resp);
        }
    }

    free(responses);
    return PAM_CONV_ERR;
}

int main(void) {
    pam_handle_t *pamh = NULL;

    struct pam_conv conv = {
        .conv = conversation,
        .appdata_ptr = NULL
    };

    int result = pam_start(
        "droidsudo-test",
        "zero",
        &conv,
        &pamh
    );

    if (result != PAM_SUCCESS) {
        fprintf(stderr, "pam_start failed: %s\n",
                pam_strerror(pamh, result));
        return 1;
    }

    printf("DroidSudo isolated PAM test\n");

    result = pam_authenticate(pamh, 0);

    if (result == PAM_SUCCESS) {
        printf("Authentication: SUCCESS\n");
    } else {
        printf("Authentication: FAILED (%s)\n",
               pam_strerror(pamh, result));
    }

    pam_end(pamh, result);

    return result == PAM_SUCCESS ? 0 : 1;
}

