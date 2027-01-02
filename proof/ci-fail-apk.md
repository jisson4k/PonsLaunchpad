<!-- Flash v1.6.0 · CI run 53300516345 · failed job: apk -->
# CI failure: apk (run 53300516345)

- Workflow: Flash CI (lean)
- Job: apk
- Commit: d3146ddfc3f211cce6f94bd997ffab3ced7190d0

## Failing tests
No failing test XML found.

## Lint
No lint text report found.

## Last 100 log lines
```
To honour the JVM settings for this build a single-use Daemon process will be forked. For more on this, please refer to https://docs.gradle.org/9.3.1/userguide/gradle_daemon.html#sec:disabling_the_daemon in the Gradle documentation.
Daemon will be stopped at the end of the build 
Calculating task graph as no cached configuration is available for tasks: assembleDebug
gradle/actions: Writing build results to /home/runner/work/_temp/.gradle-actions/build-results/__run_3-1798894683016.json

1 problem was found storing the configuration cache.
- Task `:app:processDebugNavigationResources` of type `com.android.build.gradle.internal.tasks.ProcessNavigationXmlTask`: error writing value of type 'org.gradle.api.internal.file.collections.DefaultConfigurableFileCollection'

See the complete report at file:///home/runner/work/PonsLaunchpad/PonsLaunchpad/build/reports/configuration-cache/ej6dv1l63cftg69wqatmym6vi/e9wcyrbqjcqmsnvipb4wzk54b/configuration-cache-report.html

[Incubating] Problems report is available at: file:///home/runner/work/PonsLaunchpad/PonsLaunchpad/build/reports/problems/problems-report.html

FAILURE: Build failed with an exception.

* What went wrong:
Configuration cache state could not be cached: field `__runtimeDependenciesNavigationFiles__` of task `:app:processDebugNavigationResources` of type `com.android.build.gradle.internal.tasks.ProcessNavigationXmlTask`: error writing value of type 'org.gradle.api.internal.file.collections.DefaultConfigurableFileCollection'
> Could not resolve all files for configuration ':app:debugRuntimeClasspath'.
   > Could not resolve top.yukonga.miuix.kmp:miuix-ui:0.9.5-rc06.
     Required by:
         project ':app'
      > Repository MavenRepo is disabled due to earlier error below:
         > Could not download org.jetbrains.kotlin.plugin.compose.gradle.plugin-2.4.21.jar (org.jetbrains.kotlin.plugin.compose:org.jetbrains.kotlin.plugin.compose.gradle.plugin:2.4.21)
            > Could not get resource 'https://repo.maven.apache.org/maven2/org/jetbrains/kotlin/plugin/compose/org.jetbrains.kotlin.plugin.compose.gradle.plugin/2.4.21/org.jetbrains.kotlin.plugin.compose.gradle.plugin-2.4.21.jar'.
               > Could not HEAD 'https://repo.maven.apache.org/maven2/org/jetbrains/kotlin/plugin/compose/org.jetbrains.kotlin.plugin.compose.gradle.plugin/2.4.21/org.jetbrains.kotlin.plugin.compose.gradle.plugin-2.4.21.jar'. Received status code 429 from server: Too Many Requests
> There are 5 more failures with identical causes.

* Try:
> Run with --stacktrace option to get the stack trace.
> Run with --info or --debug option to get more log output.
> Run with --scan to get full insights from a Build Scan (powered by Develocity).
> Get more help at https://help.gradle.org.

BUILD FAILED in 23s
Configuration cache entry discarded due to serialization error.
```
