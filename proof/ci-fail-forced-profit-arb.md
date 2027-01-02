<!-- Flash v1.6.0 · CI run 53304163992 · failed job: forced-profit-arb -->
# CI failure: forced-profit-arb (run 53304163992)

- Workflow: Flash CI (lean)
- Job: forced-profit
- Commit: c91d2b0cd2d53f5c6226f079b6a1c3a543a9677e

## Failing tests
No failing test XML found.

## Lint
No lint text report found.

## Last 100 log lines
```
To honour the JVM settings for this build a single-use Daemon process will be forked. For more on this, please refer to https://docs.gradle.org/9.3.1/userguide/gradle_daemon.html#sec:disabling_the_daemon in the Gradle documentation.
Daemon will be stopped at the end of the build 
Calculating task graph as no cached configuration is available for tasks: :app:testDebugUnitTest --tests app.flash.E2EProfitableTradeForkTest
gradle/actions: Writing build results to /home/runner/work/_temp/.gradle-actions/build-results/__run_3-1798896784552.json

1 problem was found storing the configuration cache.
- Task `:app:prepareRobolectricJars` of type `org.gradle.api.tasks.Copy`: error writing value of type 'org.gradle.api.internal.file.copy.SingleParentCopySpec'

See the complete report at file:///home/runner/work/PonsLaunchpad/PonsLaunchpad/build/reports/configuration-cache/c0o0mlsmjclbwgn26n1py96i8/9ll4f781pedvnlgnr2b7sv9q9/configuration-cache-report.html

[Incubating] Problems report is available at: file:///home/runner/work/PonsLaunchpad/PonsLaunchpad/build/reports/problems/problems-report.html

FAILURE: Build failed with an exception.

* What went wrong:
Configuration cache state could not be cached: field `mainSpec` of task `:app:prepareRobolectricJars` of type `org.gradle.api.tasks.Copy`: error writing value of type 'org.gradle.api.internal.file.copy.SingleParentCopySpec'
> Could not resolve all files for configuration ':app:robolectricRuntime'.
   > Could not download android-all-instrumented-14-robolectric-10818077-i7.jar (org.robolectric:android-all-instrumented:14-robolectric-10818077-i7)
      > Could not get resource 'https://repo.maven.apache.org/maven2/org/robolectric/android-all-instrumented/14-robolectric-10818077-i7/android-all-instrumented-14-robolectric-10818077-i7.jar'.
         > Could not GET 'https://repo.maven.apache.org/maven2/org/robolectric/android-all-instrumented/14-robolectric-10818077-i7/android-all-instrumented-14-robolectric-10818077-i7.jar'. Received status code 429 from server: Too Many Requests

* Try:
> Run with --stacktrace option to get the stack trace.
> Run with --info or --debug option to get more log output.
> Run with --scan to get full insights from a Build Scan (powered by Develocity).
> Get more help at https://help.gradle.org.

BUILD FAILED in 11s
Configuration cache entry discarded due to serialization error.
```
