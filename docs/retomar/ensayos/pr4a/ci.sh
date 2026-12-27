#!/usr/bin/env bash
cd /home/user/Nimbeat && git add "${@:2}" && git commit -q -F - <<M
$1

Co-Authored-By: Claude Opus 5.6 <noreply@anthropic.com>
Claude-Session: https://claude.ai/code/session_01XvWEAzUhMHcEv6HxE8XJww
M
git log --oneline | head -1; git status --short | head
