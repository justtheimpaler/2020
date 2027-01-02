import { copyFile, mkdir } from 'node:fs/promises';
import { dirname, resolve } from 'node:path';
import { fileURLToPath } from 'node:url';

const frontendDir = resolve(dirname(fileURLToPath(import.meta.url)), '..');
const docsDir = resolve(frontendDir, '..', 'docs');
const assetsDir = resolve(frontendDir, 'generated-manual-assets');

await mkdir(assetsDir, { recursive: true });
await Promise.all(['USER_MANUAL.md', 'INSTALLATION_MANUAL.md'].map(name =>
  copyFile(resolve(docsDir, name), resolve(assetsDir, name))));
