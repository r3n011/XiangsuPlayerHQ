#!/usr/bin/env python3
"""PixelPlay 2.0.0dev release 打包进度小窗口（Tkinter，读取 Gradle 日志）。"""
from pathlib import Path
import re
import tkinter as tk

ROOT = Path(__file__).resolve().parent.parent
LOG = ROOT / "build" / "release-full-dev.log"
EXIT = ROOT / "build" / "release-build.exit"

STAGES = [
    ("资源", "mergeFullReleaseResources"),
    ("KSP", "kspFullReleaseKotlin"),
    ("Kotlin", "compileFullReleaseKotlin"),
    ("Java/Hilt", "hiltJavaCompileFullRelease"),
    ("R8", "minifyFullReleaseWithR8"),
    ("APK", "packageFullRelease"),
]

BG = "#1b1b1f"
FG = "#e6e1e5"
MUTED = "#938f99"
ACCENT = "#d0bcff"
OK = "#a6e3a1"
ERR = "#f38ba8"


class ProgressWindow:
    def __init__(self, root: tk.Tk) -> None:
        self.root = root
        root.title("XiangsuPlayer 2.0.0dev 打包进度")
        root.configure(bg=BG)
        root.attributes("-topmost", True)
        root.geometry("460x190+80+80")
        root.minsize(420, 180)

        tk.Label(
            root, text="XiangsuPlayer 2.0.0dev · Release 打包进度",
            bg=BG, fg=FG, font=("Microsoft YaHei UI", 11, "bold"),
        ).pack(anchor="w", padx=18, pady=(14, 8))

        self.canvas = tk.Canvas(
            root, width=424, height=24, bg=BG, highlightthickness=0,
        )
        self.canvas.pack(padx=18)
        self.track = self.canvas.create_rectangle(
            0, 4, 424, 20, fill="#36343b", outline="",
        )
        self.fill = self.canvas.create_rectangle(
            0, 4, 0, 20, fill=ACCENT, outline="",
        )
        self.pct_text = self.canvas.create_text(
            212, 12, text="0%", fill=FG, font=("Segoe UI", 9, "bold"),
        )

        self.status = tk.Label(
            root, text="正在启动 Gradle…", bg=BG, fg=FG,
            font=("Microsoft YaHei UI", 10, "bold"), anchor="w",
        )
        self.status.pack(fill="x", padx=18, pady=(10, 2))

        self.stages = tk.Label(
            root, text="", bg=BG, fg=MUTED,
            font=("Microsoft YaHei UI", 9), anchor="w",
        )
        self.stages.pack(fill="x", padx=18, pady=2)

        self.current = tk.Label(
            root, text="", bg=BG, fg=MUTED,
            font=("Consolas", 8), anchor="w", justify="left", wraplength=424,
        )
        self.current.pack(fill="x", padx=18, pady=(2, 4))

        self.last_text = ""
        self.update()

    def update(self) -> None:
        try:
            text = LOG.read_text(encoding="utf-8", errors="ignore") if LOG.exists() else ""
            lines = [line.strip() for line in text.splitlines()]
            exit_code = EXIT.read_text(encoding="utf-8").strip() if EXIT.exists() else ""
            failed = "BUILD FAILED" in text or exit_code not in ("", "0")
            success = "BUILD SUCCESSFUL" in text

            seen = []
            for _, task in STAGES:
                pattern = rf"^> Task :app:{re.escape(task)}(?: |$)"
                if any(re.search(pattern, line) for line in lines):
                    seen.append(task)

            current_idx = max(
                (i for i, (_, task) in enumerate(STAGES) if task in seen),
                default=-1,
            )

            if success:
                pct = 100
                status = "打包完成 ✅"
                color = OK
            elif failed:
                pct = max(0, min(99, int(max(current_idx, 0) * 100 / len(STAGES))))
                status = "构建失败 ❌"
                color = ERR
            elif current_idx < 0:
                pct = 2
                status = "正在启动 Gradle…"
                color = FG
            else:
                pct = min(97, int((current_idx + 0.5) * 100 / len(STAGES)))
                status = "正在打包…"
                color = FG

            width = 424 * pct / 100
            self.canvas.coords(self.fill, 0, 4, width, 20)
            self.canvas.itemconfigure(self.fill, fill=color if failed else ACCENT)
            self.canvas.itemconfigure(self.pct_text, text=f"{pct}%")
            self.status.configure(text=status, fg=color)

            parts = []
            for i, (name, _) in enumerate(STAGES):
                if success or i < current_idx:
                    parts.append(f"{name} ✔")
                elif i == current_idx:
                    parts.append(f"{name} {'✘' if failed else '▶'}")
                else:
                    parts.append(f"{name} ·")
            self.stages.configure(text="   ".join(parts), fg=MUTED)

            last_task = next(
                (
                    line.removeprefix("> Task :app:")
                    for line in reversed(lines)
                    if line.startswith("> Task :app:")
                    and not line.endswith("UP-TO-DATE")
                ),
                "",
            )
            current_text = f"当前：{last_task}" if last_task else ""
            if failed:
                errs = [
                    line for line in lines
                    if line.startswith("e: ") or "What went wrong" in line
                ]
                if errs:
                    current_text = errs[0][:110]
            if current_text != self.last_text:
                self.current.configure(text=current_text)
                self.last_text = current_text
        except Exception as exc:  # noqa: BLE001 - 窗口不能因为读日志失败退出
            self.current.configure(text=f"读取日志失败：{exc}")

        self.root.after(1000, self.update)


if __name__ == "__main__":
    window = tk.Tk()
    ProgressWindow(window)
    window.mainloop()
