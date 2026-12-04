# PyInstaller spec for building standalone Windows Pol.exe
# Usage: pyinstaller pc/pol.spec

from PyInstaller.utils.hooks import collect_all, collect_submodules

block_cipher = None

wv_datas, wv_bins, wv_hidden = collect_all("webview")
clr_datas, clr_bins, clr_hidden = collect_all("clr_loader")

hidden = (
    collect_submodules("windows_toasts")
    + collect_submodules("winrt")
    + wv_hidden
    + clr_hidden
    + [
        "pystray._win32",
        "webview.platforms.edgechromium",
        "pythonnet",
        "PIL.ImageGrab",
        "pol.bank",
    ]
)

a = Analysis(
    ["pol.pyw"],
    pathex=["."],
    binaries=wv_bins + clr_bins,
    datas=[
        ("pol/ui", "pol/ui"),
        ("pol/pol-glass.ico", "pol"),
        ("pol/pol.ico", "pol"),
    ] + wv_datas + clr_datas,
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
    icon="pol/pol-glass.ico",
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
