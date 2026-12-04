#!/usr/bin/python3
"""Run a browser test with real Orca in a private X11/D-Bus session."""

import os
from pathlib import Path
import runpy
import shutil
import signal
import subprocess
import sys
import tempfile
import time


def start_orca(preferences, log):
    # Preserve the import order of the installed launcher. Its main() checks
    # every Orca process owned by the user, including unrelated desktop sessions.
    # Initialize the real reader directly in our private session instead.
    runpy.run_path("/usr/bin/orca", run_name="es_orca_test")
    from orca import debug, settings_manager

    debug.debugLevel = debug.LEVEL_ALL
    debug.debugFile = open(log, "w", encoding="utf-8", buffering=1)
    settings_manager.get_manager().activate(preferences, {})
    sys.path.insert(0, preferences)
    from orca import orca

    return orca.main()


def wait_until(condition, process, description):
    deadline = time.monotonic() + 20
    while not condition():
        if process.poll() is not None:
            raise RuntimeError(f"{description}: process exited with {process.returncode}")
        if time.monotonic() >= deadline:
            raise RuntimeError(f"Timed out waiting for {description}")
        time.sleep(0.1)


def stop(process):
    try:
        os.killpg(process.pid, signal.SIGTERM)
        process.wait(timeout=3)
    except subprocess.TimeoutExpired:
        os.killpg(process.pid, signal.SIGKILL)
        process.wait()
    except ProcessLookupError:
        pass


def run_session(work, artifacts, command):
    processes = []
    logs = []

    def launch(name, arguments):
        log = (artifacts / f"{name}.log").open("w", encoding="utf-8")
        logs.append(log)
        process = subprocess.Popen(arguments, stdout=log, stderr=subprocess.STDOUT,
                                   start_new_session=True)
        processes.append(process)
        return process

    try:
        speech_config = work / "speech-config"
        (speech_config / "modules").mkdir(parents=True)
        shutil.copyfile("/etc/speech-dispatcher/modules/espeak-ng.conf",
                        speech_config / "modules/espeak-ng.conf")
        # Synthesize with real eSpeak, sending audio to ALSA's null device so
        # the test does not speak through the developer's desktop speakers.
        (speech_config / "speechd.conf").write_text(
            'AddModule "espeak-ng" "sd_espeak-ng" "espeak-ng.conf"\n'
            'DefaultModule "espeak-ng"\n'
            'AudioOutputMethod "alsa"\n'
            'AudioALSADevice "null"\n'
            'DisableAutoSpawn\n', encoding="utf-8")
        speech_logs = work / "speech-logs"
        speech_logs.mkdir()
        socket = work / "speech.sock"
        os.environ["SPEECHD_ADDRESS"] = "unix_socket:" + str(socket)
        speech = launch("speech", ["speech-dispatcher", "-s", "-S", str(socket),
                                  "-P", str(work / "speech.pid"), "-L", str(speech_logs),
                                  "-C", str(speech_config)])
        wait_until(socket.exists, speech, "Speech Dispatcher")
        wm = launch("window-manager", ["xfwm4", "--compositor=off"])
        wait_until(lambda: "window id" in subprocess.run(
            ["xprop", "-root", "_NET_SUPPORTING_WM_CHECK"], capture_output=True,
            text=True, check=True).stdout, wm, "X11 window manager")
        preferences = work / "preferences"
        preferences.mkdir()
        orca_log = artifacts / "orca.log"
        orca = launch("orca-process", ["/usr/bin/python3", str(Path(__file__).resolve()),
                                      "--orca", str(preferences), str(orca_log)])
        wait_until(lambda: orca_log.exists() and "Starting Atspi main event loop" in
                   orca_log.read_text(encoding="utf-8"), orca, "Orca event loop")
        os.environ["ES_ORCA_TEST"] = "true"
        os.environ["ES_ORCA_LOG"] = str(orca_log)
        print(f"Chrome + Orca: artifacts in {artifacts}", flush=True)
        return subprocess.run(command, check=False).returncode
    finally:
        for process in reversed(processes):
            stop(process)
        for log in logs:
            log.close()


def main():
    if len(sys.argv) > 1 and sys.argv[1] == "--orca":
        return start_orca(sys.argv[2], sys.argv[3])
    if len(sys.argv) > 1 and sys.argv[1] == "--session":
        return run_session(Path(sys.argv[2]), Path(sys.argv[3]), sys.argv[4:])
    if len(sys.argv) < 2:
        print(f"Usage: {sys.argv[0]} <test command> [arguments...]", file=sys.stderr)
        return 2
    for executable in ["dbus-run-session", "xvfb-run", "xfwm4", "xprop",
                       "speech-dispatcher", "google-chrome", "orca", "fusermount3"]:
        if shutil.which(executable) is None:
            raise RuntimeError(f"Required executable not found: {executable}")
    artifacts = Path("target/playwright-artifacts/orca").resolve()
    artifacts.mkdir(parents=True, exist_ok=True)
    with tempfile.TemporaryDirectory(prefix="es-orca-") as directory:
        work = Path(directory)
        runtime = work / "runtime"
        runtime.mkdir(mode=0o700)
        environment = os.environ.copy()
        for key in ["AT_SPI_BUS_ADDRESS", "SESSION_MANAGER", "WAYLAND_DISPLAY"]:
            environment.pop(key, None)
        environment.update({"XDG_RUNTIME_DIR": str(runtime),
                            "XDG_CONFIG_HOME": str(work / "config"),
                            "XDG_SESSION_TYPE": "x11", "GSETTINGS_BACKEND": "memory",
                            "GTK_USE_PORTAL": "0", "NO_AT_BRIDGE": "0",
                            "GIO_USE_VFS": "local", "GVFS_DISABLE_FUSE": "1"})
        try:
            return subprocess.run(["dbus-run-session", "--", "xvfb-run", "-a",
                                   "/usr/bin/python3", str(Path(__file__).resolve()),
                                   "--session", str(work), str(artifacts), *sys.argv[1:]],
                                  env=environment, check=False).returncode
        finally:
            # Desktop portals can leave FUSE mounts after the private bus exits.
            for mount in [runtime / "doc", runtime / "gvfs"]:
                subprocess.run(["fusermount3", "-uz", str(mount)],
                               stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL,
                               check=False)


if __name__ == "__main__":
    sys.exit(main())
