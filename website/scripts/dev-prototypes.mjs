import { spawn } from "node:child_process";

const child = spawn(
  process.platform === "win32" ? "npx.cmd" : "npx",
  ["next", "dev", "-p", process.env.PORT || "3000"],
  {
    stdio: "inherit",
    shell: process.platform === "win32",
    env: { ...process.env, LINE_PROTOTYPES: "1" },
  },
);

child.on("exit", (code) => process.exit(code ?? 0));
