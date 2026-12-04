# PyInstaller spec for building standalone Windows Pol.exe
# Usage: pyinstaller pc/pol.spec

from PyInstaller.utils.hooks import collect_submodules

block_cipher = None

hidden = (
    collect_submodules("windows_toasts")
    + collect_submodules("winrt")
    + ["pystray._win32", "webview.platforms.edgechromium", "clr_loader", "pythonnet"]
)

a = Analysis(
    ["pol.pyw"],
    pathex=["."],
    binaries=[],
    datas=[
        ("pol/ui", "pol/ui"),
        ("pol/pol-glass.ico", "pol"),
        ("pol/pol.ico", "pol"),
    ],
    hiddenimports=hidden,
    hookspath=[],
    hooksconfig={},
    runtime_hooks=[],
    excludes=["tkinter", "matplotlib", "numpy", "scipy", "pandas"],
    win_no_prefer_redirects=False,
    win_private_assemblies=False,
    cipher=block_cipher,
    noarchive=False,
)

pyz = PYZ(a.pure, a.zipped_data, cipher=block_cipher)

exe = EXE(
    pyz,
    a.scripts,
    [],
    exclude_binaries=True,
    name="Pol",
    debug=False,
    bootloader_ignore_signals=False,
    strip=False,
    upx=False,
    console=False,
    disable_windowed_traceback=False,
    icon="pol/pol.ico",
)

coll = COLLECT(
    exe,
    a.binaries,
    a.zipfiles,
    a.datas,
    strip=False,
    upx=False,
    name="Pol",
)
