#!/usr/bin/env bash
# ci.sh "<mensaje>" archivos…
m=$1; shift; cd /home/user/Nimbeat; git add -- "$@" && git commit -q -m "$m

Co-Authored-By: Claude Opus 5.6 <noreply@anthropic.com>
Claude-Session: https://claude.ai/code/session_01XvWEAzUhMHcEv6HxE8XJww" && git log --oneline -1 && git status --short
