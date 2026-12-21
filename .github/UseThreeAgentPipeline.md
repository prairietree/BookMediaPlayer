## How To Use Full 3-Agent Pipeline

1. **You**: Create `.agent-tasks/sleep-timer-progress.md` with two sentences describing what you want, open Task Planner, and say "Plan .agent-tasks/sleep-timer-progress.md".
2. **Task Planner (Terra)**: Reads your codebase, asks any needed questions, replaces your short note with a tight, file-accurate blueprint, and shows a Start Local Build button.
3. **Android Builder (Local Qwen4-35B)**: Reads the blueprint, writes the Kotlin/Compose code, runs `./gradlew compileDebugKotlin`, logs its notes underneath the spec, and shows a Run Code Review button.
4. **Android Reviewer (Terra)**: Audits the diff against the spec and your Android checklist, appends `## Code Review` at the bottom of the same file, and shows Fix Review Findings if anything needs attention.
