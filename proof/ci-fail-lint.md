<!-- Flash v1.6.0 · CI run 53299603567 · failed job: lint -->
# CI failure: lint (run 53299603567)

- Workflow: Flash CI (lean)
- Job: lint
- Commit: c0117b186fe2ec42c90c05e5389ac9eb1d9d6573

## Failing tests
No failing test XML found.

## Lint
```
/home/runner/work/PonsLaunchpad/PonsLaunchpad/app/src/main/java/app/flash/engine/TernarySearch.kt:11: Error: Field requires API level 33 (current min is 24): java.math.BigInteger#TWO [NewApi]
    private val TWO = BigInteger.TWO
                      ~~~~~~~~~~~~~~

   Explanation for issues of type "NewApi":
   This check scans through all the Android API calls in the application and
   warns about any calls that are not available on all versions targeted by
   this application (according to its minimum SDK attribute in the manifest).

   If you really want to use this API and don't need to support older devices
   just set the minSdkVersion in your build.gradle or AndroidManifest.xml
   files.

   If your code is deliberately accessing newer APIs, and you have ensured
   (e.g. with conditional execution) that this code will only ever be called
   on a supported platform, then you can annotate your class or method with
   the @TargetApi annotation specifying the local minimum SDK to apply, such
   as @TargetApi(11), such that this check considers 11 rather than your
   manifest file's minimum SDK as the required API level.

   If you are deliberately setting android: attributes in style definitions,
   make sure you place this in a values-vNN folder in order to avoid running
   into runtime conflicts on certain devices where manufacturers have added
   custom attributes whose ids conflict with the new ones on later platforms.

   Similarly, you can use tools:targetApi="11" in an XML file to indicate that
   the element will only be inflated in an adequate context.

/home/runner/work/PonsLaunchpad/PonsLaunchpad/app/src/main/AndroidManifest.xml:27: Warning: Redundant label can be removed [RedundantLabel]
            android:label="@string/app_name"
            ~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~

   Explanation for issues of type "RedundantLabel":
   When an activity does not have a label attribute, it will use the one from
   the application tag. Since the application has already specified the same
   label, the label on this activity can be omitted.

/home/runner/work/PonsLaunchpad/PonsLaunchpad/gradle/wrapper/gradle-wrapper.properties:3: Warning: A newer version of Gradle than 9.3.1 is available: 9.9.4 [AndroidGradlePluginVersion]
distributionUrl=https\://services.gradle.org/distributions/gradle-9.3.1-bin.zip
                ~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~
/home/runner/work/PonsLaunchpad/PonsLaunchpad/gradle/libs.versions.toml:2: Warning: A newer version of com.android.application than 9.1.1 is available: 9.5.3 [AndroidGradlePluginVersion]
agp = "9.1.1"
      ~~~~~~~

   Explanation for issues of type "AndroidGradlePluginVersion":
   This detector looks for usage of the Android Gradle Plugin where the
   version you are using is not the current stable release. Using older
   versions is fine, and there are cases where you deliberately want to stick
   with an older version. However, you may simply not be aware that a more
   recent version is available, and that is what this lint check helps find.

/home/runner/work/PonsLaunchpad/PonsLaunchpad/gradle/libs.versions.toml:3: Warning: A newer version of androidx.core:core-ktx than 1.18.0 is available: 1.20.0 [GradleDependency]
coreKtx = "1.18.0"
          ~~~~~~~~
/home/runner/work/PonsLaunchpad/PonsLaunchpad/gradle/libs.versions.toml:7: Warning: A newer version of androidx.lifecycle:lifecycle-runtime-ktx than 2.8.7 is available: 2.11.1 [GradleDependency]
lifecycleRuntimeKtx = "2.8.7"
                      ~~~~~~~
/home/runner/work/PonsLaunchpad/PonsLaunchpad/gradle/libs.versions.toml:8: Warning: A newer version of androidx.lifecycle:lifecycle-viewmodel-compose than 2.8.7 is available: 2.11.1 [GradleDependency]
lifecycleViewmodelCompose = "2.8.7"
                            ~~~~~~~
/home/runner/work/PonsLaunchpad/PonsLaunchpad/gradle/libs.versions.toml:9: Warning: A newer version of androidx.lifecycle:lifecycle-runtime-compose than 2.8.7 is available: 2.11.1 [GradleDependency]
lifecycleRuntimeCompose = "2.8.7"
                          ~~~~~~~
/home/runner/work/PonsLaunchpad/PonsLaunchpad/gradle/libs.versions.toml:10: Warning: A newer version of androidx.activity:activity-compose than 1.11.0 is available: 1.13.1 [GradleDependency]
activityCompose = "1.11.0"
                  ~~~~~~~~
/home/runner/work/PonsLaunchpad/PonsLaunchpad/gradle/libs.versions.toml:12: Warning: A newer version of androidx.compose:compose-bom than 2026.06.01 is available: 2026.12.00 [GradleDependency]
composeBom = "2026.06.01"
             ~~~~~~~~~~~~
/home/runner/work/PonsLaunchpad/PonsLaunchpad/gradle/libs.versions.toml:14: Warning: A newer version of androidx.test:core than 1.6.1 is available: 1.7.0 [GradleDependency]
core = "1.6.1"
       ~~~~~~~
/home/runner/work/PonsLaunchpad/PonsLaunchpad/gradle/libs.versions.toml:15: Warning: A newer version of androidx.test:runner than 1.6.2 is available: 1.7.0 [GradleDependency]
runner = "1.6.2"
         ~~~~~~~

   Explanation for issues of type "GradleDependency":
   This detector looks for usages of libraries where the version you are using
   is not the current stable release. Using older versions is fine, and there
   are cases where you deliberately want to stick with an older version.
   However, you may simply not be aware that a more recent version is
   available, and that is what this lint check helps find.

/home/runner/work/PonsLaunchpad/PonsLaunchpad/gradle/libs.versions.toml:11: Warning: A newer version of org.jetbrains.kotlin.plugin.compose than 2.4.21 is available: 2.5.0 [NewerVersionAvailable]
kotlin = "2.4.21"
         ~~~~~~~~
/home/runner/work/PonsLaunchpad/PonsLaunchpad/gradle/libs.versions.toml:13: Warning: A newer version of org.jetbrains.kotlinx:kotlinx-coroutines-test than 1.10.2 is available: 1.11.0 [NewerVersionAvailable]
kotlinxCoroutinesTest = "1.10.2"
                        ~~~~~~~~
/home/runner/work/PonsLaunchpad/PonsLaunchpad/gradle/libs.versions.toml:16: Warning: A newer version of org.jetbrains.kotlinx:kotlinx-coroutines-android than 1.10.2 is available: 1.11.0 [NewerVersionAvailable]
kotlinxCoroutinesAndroid = "1.10.2"
                           ~~~~~~~~
/home/runner/work/PonsLaunchpad/PonsLaunchpad/gradle/libs.versions.toml:17: Warning: A newer version of org.jetbrains.kotlinx:kotlinx-coroutines-core than 1.10.2 is available: 1.11.0 [NewerVersionAvailable]
kotlinxCoroutinesCore = "1.10.2"
                        ~~~~~~~~
/home/runner/work/PonsLaunchpad/PonsLaunchpad/gradle/libs.versions.toml:18: Warning: A newer version of com.squareup.okhttp3:okhttp than 4.10.0 is available: 5.5.1 [NewerVersionAvailable]
okhttp = "4.10.0"
         ~~~~~~~~
/home/runner/work/PonsLaunchpad/PonsLaunchpad/gradle/libs.versions.toml:19: Warning: A newer version of org.robolectric:robolectric than 4.16.1 is available: 4.19 [NewerVersionAvailable]
robolectric = "4.16.1"
              ~~~~~~~~
/home/runner/work/PonsLaunchpad/PonsLaunchpad/gradle/libs.versions.toml:20: Warning: A newer version of org.web3j:core than 4.8.9-android is available: 6.2.0 [NewerVersionAvailable]
web3jCore = "4.8.9-android"
            ~~~~~~~~~~~~~~~
/home/runner/work/PonsLaunchpad/PonsLaunchpad/gradle/libs.versions.toml:21: Warning: A newer version of top.yukonga.miuix.kmp:miuix-icons-symbol than 0.9.5-rc06 is available: 0.9.5-rc08 [NewerVersionAvailable]
miuix = "0.9.5-rc06"
        ~~~~~~~~~~~~
/home/runner/work/PonsLaunchpad/PonsLaunchpad/gradle/libs.versions.toml:21: Warning: A newer version of top.yukonga.miuix.kmp:miuix-nav than 0.9.5-rc06 is available: 0.9.5-rc08 [NewerVersionAvailable]
miuix = "0.9.5-rc06"
        ~~~~~~~~~~~~
/home/runner/work/PonsLaunchpad/PonsLaunchpad/gradle/libs.versions.toml:21: Warning: A newer version of top.yukonga.miuix.kmp:miuix-preference than 0.9.5-rc06 is available: 0.9.5-rc08 [NewerVersionAvailable]
miuix = "0.9.5-rc06"
        ~~~~~~~~~~~~
/home/runner/work/PonsLaunchpad/PonsLaunchpad/gradle/libs.versions.toml:21: Warning: A 
```

## Last 100 log lines
```


> Task :app:lintDebug FAILED
Lint found 1 error, 93 warnings, 1 hint. First failure:

/home/runner/work/PonsLaunchpad/PonsLaunchpad/app/src/main/java/app/flash/engine/TernarySearch.kt:11: Error: Field requires API level 33 (current min is 24): java.math.BigInteger#TWO [NewApi]
    private val TWO = BigInteger.TWO
                      ~~~~~~~~~~~~~~

   Explanation for issues of type "NewApi":
   This check scans through all the Android API calls in the application and
   warns about any calls that are not available on all versions targeted by
   this application (according to its minimum SDK attribute in the manifest).

   If you really want to use this API and don't need to support older devices
   just set the minSdkVersion in your build.gradle or AndroidManifest.xml
   files.

   If your code is deliberately accessing newer APIs, and you have ensured
   (e.g. with conditional execution) that this code will only ever be called
   on a supported platform, then you can annotate your class or method with
   the @TargetApi annotation specifying the local minimum SDK to apply, such
   as @TargetApi(11), such that this check considers 11 rather than your
   manifest file's minimum SDK as the required API level.

   If you are deliberately setting android: attributes in style definitions,
   make sure you place this in a values-vNN folder in order to avoid running
   into runtime conflicts on certain devices where manufacturers have added
   custom attributes whose ids conflict with the new ones on later platforms.

   Similarly, you can use tools:targetApi="11" in an XML file to indicate that
   the element will only be inflated in an adequate context.


The full lint text report is located at:
  /home/runner/work/PonsLaunchpad/PonsLaunchpad/app/build/intermediates/lint_intermediate_text_report/debug/lintReportDebug/lint-results-debug.txt
gradle/actions: Writing build results to /home/runner/work/_temp/.gradle-actions/build-results/__run-1798894151405.json

[Incubating] Problems report is available at: file:///home/runner/work/PonsLaunchpad/PonsLaunchpad/build/reports/problems/problems-report.html

FAILURE: Build failed with an exception.

* What went wrong:
Execution failed for task ':app:lintDebug'.
> Lint found errors in the project; aborting build.
  
  Fix the issues identified by lint, or create a baseline to see only new errors.
  To create a baseline, run `gradlew updateLintBaseline` after adding the following to the module's build.gradle file:
  ```
  android {
      lint {
          baseline = file("lint-baseline.xml")
      }
  }
  ```
  For more details, see https://developer.android.com/studio/write/lint#snapshot
  
  Lint found 1 error, 93 warnings, 1 hint. First failure:
  
  /home/runner/work/PonsLaunchpad/PonsLaunchpad/app/src/main/java/app/flash/engine/TernarySearch.kt:11: Error: Field requires API level 33 (current min is 24): java.math.BigInteger#TWO [NewApi]
      private val TWO = BigInteger.TWO
                        ~~~~~~~~~~~~~~
  
     Explanation for issues of type "NewApi":
     This check scans through all the Android API calls in the application and
     warns about any calls that are not available on all versions targeted by
     this application (according to its minimum SDK attribute in the manifest).
  
     If you really want to use this API and don't need to support older devices
     just set the minSdkVersion in your build.gradle or AndroidManifest.xml
     files.
  
     If your code is deliberately accessing newer APIs, and you have ensured
     (e.g. with conditional execution) that this code will only ever be called
     on a supported platform, then you can annotate your class or method with
     the @TargetApi annotation specifying the local minimum SDK to apply, such
     as @TargetApi(11), such that this check considers 11 rather than your
     manifest file's minimum SDK as the required API level.
  
     If you are deliberately setting android: attributes in style definitions,
     make sure you place this in a values-vNN folder in order to avoid running
     into runtime conflicts on certain devices where manufacturers have added
     custom attributes whose ids conflict with the new ones on later platforms.
  
     Similarly, you can use tools:targetApi="11" in an XML file to indicate that
     the element will only be inflated in an adequate context.
  
  
  The full lint text report is located at:
    /home/runner/work/PonsLaunchpad/PonsLaunchpad/app/build/intermediates/lint_intermediate_text_report/debug/lintReportDebug/lint-results-debug.txt

* Try:
> Run with --stacktrace option to get the stack trace.
> Run with --info or --debug option to get more log output.
> Run with --scan to get full insights from a Build Scan (powered by Develocity).
> Get more help at https://help.gradle.org.

BUILD FAILED in 2m
29 actionable tasks: 29 executed
Configuration cache entry stored.
```
