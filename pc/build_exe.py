"""Builds a standalone Windows bundle in pc/dist/Pol/Pol.exe using PyInstaller."""
import os
import subprocess
import sys

HERE = os.path.dirname(os.path.abspath(__file__))


def main():
    # Ensure pol.ico exists before bundling
    sys.path.insert(0, HERE)
    from pol.brand import icon_file
    icon_file()

    cmd = [sys.executable, "-m", "PyInstaller", "--noconfirm", "--clean", "pol.spec"]
    print("Running:", " ".join(cmd))
    res = subprocess.run(cmd, cwd=HERE)
    sys.exit(res.returncode)


if __name__ == "__main__":
    main()
