# Development Guidelines

## Test Coverage

The `codecov/patch` check fails the PR if coverage of the changed lines is below the target in `codecov.yml`. Codecov counts a line as covered only if all its branches are covered, so add tests for every new branch, including null checks and error paths.
