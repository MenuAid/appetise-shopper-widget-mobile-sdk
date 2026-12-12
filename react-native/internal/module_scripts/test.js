#!/usr/bin/env node
const { spawnSyncWithAutoShell } = require('./util');

const args = process.argv.slice(2);
// Watch when run by hand in a terminal.
if (
  process.stdout.isTTY &&
  !process.env.CI &&
  !process.env.EXPO_NONINTERACTIVE &&
  !args.includes('--watch')
) {
  args.push('--watch');
}

const result = spawnSyncWithAutoShell('jest', args, { stdio: 'inherit' });
process.exit(result.status ?? 1);
