#!/usr/bin/env python3
"""显示 PixelPlay release 打包进度（读取 Gradle 日志，不修改任何状态）。"""
from pathlib import Path
import sys

ROOT = Path(__file__).resolve().parent.parent
LOG = Path(sys.argv[1]) if len(sys.argv) > 1 else ROOT / "build" / "release-full-dev.log"
EXIT = ROOT / "build" / "release-build.exit"

# 关键里程碑：Gradle 会先打印 > Task 行，所以最后一个出现的阶段算“进行中”
STAGES = [
    ("资源合并", "mergeFullReleaseResources"),
    ("KSP 注解处理", "kspFullReleaseKotlin"),
    ("Kotlin 编译", "compileFullReleaseKotlin"),
    ("Java / Hilt 编译", "hiltJavaCompileFullRelease"),
    ("R8 压缩混淆", "minifyFullReleaseWithR8"),
    ("APK 打包", "packageFullRelease"),
]


def bar(done: int, total: int, width: int = 24) -> str:
    filled = int(width * done / max(total, 1))
    return "█" * filled + "░" * (width - filled)


def main() -> int:
    text = LOG.read_text(encoding="utf-8", errors="ignore") if LOG.exists() else ""
    lines = [line.strip() for line in text.splitlines()]
    last_tasks = [
        line for line in lines
        if line.startswith("> Task ") or line.startswith("> Configure")
    ]

    exit_code = EXIT.read_text(encoding="utf-8").strip() if EXIT.exists() else ""
    failed = "BUILD FAILED" in text or (exit_code not in ("", "0"))
    success = "BUILD SUCCESSFUL" in text

    # 找到已出现的最靠后阶段；正在执行的任务算“进行中”而不是已完成
    # 必须匹配完整任务名，避免 packageFullRelease 误命中 packageFullReleaseResources
    import re

    seen_tasks = set()
    for task in [task for _, task in STAGES]:
        pattern = rf"^> Task :app:{re.escape(task)}(?: |$)"
        if any(re.search(pattern, line) for line in lines):
            seen_tasks.add(task)
    current_stage = max(
        (i for i, (_, task) in enumerate(STAGES) if task in seen_tasks),
        default=-1,
    )
    stage_state = []
    for i, (name, task) in enumerate(STAGES):
        if success:
            mark = "✔"
        elif i < current_stage:
            mark = "✔"
        elif i == current_stage and not failed:
            mark = "▶"
        elif i == current_stage and failed:
            mark = "✘"
        else:
            mark = "·"
        stage_state.append((name, mark))

    if success:
        pct = 100
        status = "✅ 打包完成"
    elif failed:
        pct = min(99, int(max(current_stage, 0) * 100 / len(STAGES)))
        status = "❌ 构建失败"
    elif current_stage < 0:
        pct = 2
        status = "⏳ 正在启动 Gradle"
    else:
        pct = min(97, int((current_stage + 0.5) * 100 / len(STAGES)))
        status = "⏳ 正在打包"

    print(f"\nPixelPlay 2.0.0dev Release 打包进度  {bar(pct, 100)}  {pct}%")
    print(f"状态：{status}   日志：{LOG}")
    print("-" * 62)
    for name, mark in stage_state:
        print(f"  {mark} {name}")
    print("-" * 62)
    current = next(
        (line for line in reversed(last_tasks) if line != "> Task :app:preBuild UP-TO-DATE"),
        "",
    )
    if current:
        print(f"当前：{current}")
    if failed:
        errs = [
            line for line in lines
            if line.startswith("e: ") or "FAILED" in line or "What went wrong" in line
        ]
        if errs:
            print("\n错误摘要：")
            for line in errs[:8]:
                print("  " + line)
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
