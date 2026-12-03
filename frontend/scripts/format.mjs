import { execFileSync } from "node:child_process";
import { readFile, writeFile } from "node:fs/promises";
import { fileURLToPath } from "node:url";
import path from "node:path";
import * as prettier from "prettier";
import java from "prettier-plugin-java";

const root = fileURLToPath(new URL("../../", import.meta.url));
const baseline = "f461038"; // Adopt formatting from TG-026 without rewriting accepted tasks.
const mode = process.argv[2];
if (!["--write", "--check"].includes(mode)) throw new Error("Expected --write or --check");

function gitFiles(args) {
  return execFileSync("git", args, { cwd: root, encoding: "utf8" }).split("\0").filter(Boolean);
}

const files = new Set([
  ...gitFiles(["diff", "--diff-filter=ACMRT", "--name-only", "-z", baseline, "--"]),
  ...gitFiles(["ls-files", "--others", "--exclude-standard", "-z"]),
]);
for (const file of [...files].sort()) {
  if (!/^(backend\/src|frontend\/(src|scripts))\/.*\.(java|[cm]?js|tsx?|css)$/.test(file)) continue;
  const location = path.join(root, file);
  const source = await readFile(location, "utf8");
  const formatted = await prettier.format(source, {
    filepath: file,
    plugins: [java],
    tabWidth: file.endsWith(".java") ? 4 : 2,
    printWidth: 110,
    endOfLine: "auto",
  });
  if (source === formatted) continue;
  if (mode === "--write") await writeFile(location, formatted);
  else {
    process.stderr.write(`Formatting required: ${file}\n`);
    process.exitCode = 1;
  }
}
