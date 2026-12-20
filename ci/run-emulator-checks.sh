#!/bin/bash
# The device run: the main script, then the empty build, then the verdict.
#
# The empty build is the file most downloads will be, so its check runs even when the main script
# fails: a check that has nothing to do with the empty build must not hide whether the empty build
# works. Both failures are printed, and the step fails if either did.
python3 ci/emulator-check.py; main=$?
python3 ci/empty-build-check.py; empty=$?
[ "$main" -eq 0 ] || echo 'the main device script failed, see above'
[ "$empty" -eq 0 ] || echo 'the empty-build check failed, see above'
[ "$main" -eq 0 ] && [ "$empty" -eq 0 ]
