// Execute the actual POSIX capture core, with real fork/exit and synthetic secrets.
// No Android, JVM injection, ByteHook or headset acceptance is simulated as real.
#include "java_output_capture.h"
#include <cassert>
#include <fcntl.h>
#include <string>
#include <sys/wait.h>
#include <unistd.h>

int main(int argc, char** argv) {
    assert(argc == 2);
    std::string dir = argv[1], path = dir + "/runtime.log", journal = dir + "/native-exit.json";
    int fd = open(path.c_str(), O_WRONLY | O_CREAT | O_TRUNC, 0600);
    assert(fd >= 0);
    close(fd);
    const char* secrets[] = {"synthetic-exact-secret"};
    assert(spudzware_capture_start(path.c_str(), journal.c_str(), secrets, 1, nullptr) == 0);
    spudzware_runtime_detail("JLI_LAUNCH_ENTER", 0, "synthetic HOST boundary; not Minecraft", "fixture");
    spudzware_runtime_detail("EGL_CONTEXT_CURRENT", 0, "Authorization: Bearer synthetic-bearer synthetic-exact-secret", "fixture");
    pid_t child = fork();
    assert(child >= 0);
    if (!child) {
        spudzware_observe_exit_method(127, "_exit");
        _exit(127);
    }
    int status = 0;
    assert(waitpid(child, &status, 0) == child && WIFEXITED(status) && WEXITSTATUS(status) == 127);
    const char continued[] = "Parent continues after fork child exit; this is not gameplay.\n";
    assert(write(1, continued, sizeof(continued) - 1) == sizeof(continued) - 1);
    spudzware_observe_exit_method(0, "exit");
    return 0;
}
