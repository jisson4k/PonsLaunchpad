<!-- Flash v1.6.0 · CI run 53300516345 · failed job: forced-profit-eth -->
# CI failure: forced-profit-eth (run 53300516345)

- Workflow: Flash CI (lean)
- Job: forced-profit
- Commit: d3146ddfc3f211cce6f94bd997ffab3ced7190d0

## Failing tests
### TEST-app.flash.E2EProfitableTradeForkTest.xml
```
<?xml version="1.0" encoding="UTF-8"?>
<testsuite name="app.flash.E2EProfitableTradeForkTest" tests="1" skipped="0" failures="1" errors="0" timestamp="2027-01-02T12:59:32.967Z" hostname="runnervmtxfie" time="268.519">
  <properties/>
  <testcase name="scannerFindsGreenAndPipelineLandsProfitOnBaseFork" classname="app.flash.E2EProfitableTradeForkTest" time="268.176">
    <failure message="java.lang.AssertionError: Scanner did not find the skewed Uni round trip as green.&#10;cycle 1: deals=0 greens=0 errors=[] notes=[Ethereum: cycle deadline hit, partial results kept] dropped=[]&#10;  &#10;cycle 2: deals=0 greens=0 errors=[] notes=[Ethereum: no verified lender holds WETH] dropped=[]&#10;  &#10;cycle 3: deals=0 greens=0 errors=[] notes=[Ethereum: no verified lender holds WETH] dropped=[]&#10;  &#10;cycle 4: deals=0 greens=0 errors=[] notes=[Ethereum: no verified lender holds WETH] dropped=[]&#10;  &#10;cycle 5: deals=0 greens=0 errors=[] notes=[Ethereum: cycle deadline hit, partial results kept] dropped=[]&#10;  &#10;cycle 6: deals=0 greens=0 errors=[] notes=[Ethereum: no verified lender holds WETH] dropped=[]&#10;  &#10;cycle 7: deals=0 greens=0 errors=[] notes=[Ethereum: no verified lender holds WETH] dropped=[]&#10;  &#10;cycle 8: deals=0 greens=0 errors=[] notes=[Ethereum: no verified lender holds WETH] dropped=[]&#10;  &#10;" type="java.lang.AssertionError">java.lang.AssertionError: Scanner did not find the skewed Uni round trip as green.
cycle 1: deals=0 greens=0 errors=[] notes=[Ethereum: cycle deadline hit, partial results kept] dropped=[]
  
cycle 2: deals=0 greens=0 errors=[] notes=[Ethereum: no verified lender holds WETH] dropped=[]
  
cycle 3: deals=0 greens=0 errors=[] notes=[Ethereum: no verified lender holds WETH] dropped=[]
  
cycle 4: deals=0 greens=0 errors=[] notes=[Ethereum: no verified lender holds WETH] dropped=[]
  
cycle 5: deals=0 greens=0 errors=[] notes=[Ethereum: cycle deadline hit, partial results kept] dropped=[]
  
cycle 6: deals=0 greens=0 errors=[] notes=[Ethereum: no verified lender holds WETH] dropped=[]
  
cycle 7: deals=0 greens=0 errors=[] notes=[Ethereum: no verified lender holds WETH] dropped=[]
  
cycle 8: deals=0 greens=0 errors=[] notes=[Ethereum: no verified lender holds WETH] dropped=[]
  

	at org.junit.Assert.fail(Assert.java:89)
	at org.junit.Assert.assertTrue(Assert.java:42)
	at app.flash.E2EProfitableTradeForkTest$scannerFindsGreenAndPipelineLandsProfitOnBaseFork$1.invokeSuspend(E2EProfitableTradeForkTest.kt:154)
	at kotlin.coroutines.jvm.internal.BaseContinuationImpl.resumeWith(ContinuationImpl.kt:34)
	at kotlinx.coroutines.internal.ScopeCoroutine.afterResume(Scopes.kt:35)
	at kotlinx.coroutines.AbstractCoroutine.resumeWith(AbstractCoroutine.kt:101)
	at kotlin.coroutines.jvm.internal.BaseContinuationImpl.resumeWith(ContinuationImpl.kt:47)
	at kotlinx.coroutines.DispatchedTask.run(DispatchedTask.kt:100)
	at kotlinx.coroutines.EventLoopImplBase.processNextEvent(EventLoop.common.kt:263)
	at kotlinx.coroutines.BlockingCoroutine.joinBlocking(Builders.kt:94)
	at kotlinx.coroutines.BuildersKt__BuildersKt.runBlocking(Builders.kt:70)
	at kotlinx.coroutines.BuildersKt.runBlocking(Unknown Source)
	at kotlinx.coroutines.BuildersKt__BuildersKt.runBlocking$default(Builders.kt:48)
	at kotlinx.coroutines.BuildersKt.runBlocking$default(Unknown Source)
	at app.flash.E2EProfitableTradeForkTest.scannerFindsGreenAndPipelineLandsProfitOnBaseFork(E2EProfitableTradeForkTest.kt:63)
	at java.base/jdk.internal.reflect.DirectMethodHandleAccessor.invoke(DirectMethodHandleAccessor.java:103)
	at java.base/java.lang.reflect.Method.invoke(Method.java:580)
	at org.junit.runners.model.FrameworkMethod$1.runReflectiveCall(FrameworkMethod.java:59)
	at org.junit.internal.runners.model.ReflectiveCallable.run(ReflectiveCallable.java:12)
	at org.junit.runners.model.FrameworkMethod.invokeExplosively(FrameworkMethod.java:56)
	at org.junit.internal.runners.statements.InvokeMethod.evaluate(InvokeMethod.java:17)
	at org.junit.runners.ParentRunner$3.evaluate(ParentRunner.java:306)
	at org.robolectric.RobolectricTestRunner$HelperTestRunner$1.evaluate(RobolectricTestRunner.java:524)
	at org.robolectric.internal.SandboxTestRunner.executeInSandbox(SandboxTestRunner.java:494)
	at org.robolectric.internal.SandboxTestRunner.access$900(SandboxTestRunner.java:67)
	at org.robolectric.internal.SandboxTestRunner$7.evaluate(SandboxTestRunner.java:442)
	at org.junit.runners.BlockJUnit4ClassRunner$1.evaluate(BlockJUnit4ClassRunner.java:100)
	at org.junit.runners.ParentRunner.runLeaf(ParentRunner.java:366)
	at org.junit.runners.BlockJUnit4ClassRunner.runChild(BlockJUnit4ClassRunner.java:103)
	at org.robolectric.internal.SandboxTestRunner.access$600(SandboxTestRunner.java:67)
	at org.robolectric.internal.SandboxTestRunner$6.evaluate(SandboxTestRunner.java:333)
	at org.robolectric.internal.SandboxTestRunner$3.evaluate(SandboxTestRunner.java:233)
	at org.robolectric.internal.SandboxTestRunner$5.lambda$evaluate$0(SandboxTestRunner.java:317)
	at org.robolectric.internal.bytecode.Sandbox.lambda$runOnMainThread$0(Sandbox.java:101)
	at java.base/java.util.concurrent.FutureTask.run(FutureTask.java:317)
	at java.base/java.util.concurrent.ThreadPoolExecutor.runWorker(ThreadPoolExecutor.java:1144)
	at java.base/java.util.concurrent.ThreadPoolExecutor$Worker.run(ThreadPoolExecutor.java:642)
	at java.base/java.lang.Thread.run(Thread.java:1583)
</failure>
  </testcase>
  <system-out><![CDATA[E2E DEPLOY send result: Sent(txHash=0x7568dac7be8d7155848298d61bfd3aaed0fc5f6f90c25790034f2cdc40eacb93)
E2E DEPLOY receipt: EvmReceipt(statusOk=true, gasUsed=2556268, effectiveGasPrice=398528072, blockNumber=26764695, contractAddress=0x02e5503dc0d4f8f94c193ae3810c92096271aa8a, logs=[EvmLog(address=0x02e5503dc0d4f8f94c193ae3810c92096271aa8a, topics=[0xa15b89ddfd4f8f39b42c00d0e35440aa574da8d20d9e1d886e42edf16ce9ad4c, 0x0000000000000000000000006a000f20005980200259b80c5102003040001068], data=0x0000000000000000000000000000000000000000000000000000000000000001, blockNumber=26764695), EvmLog(address=0x02e5503dc0d4f8f94c193ae3810c92096271aa8a, topics=[0xa15b89ddfd4f8f39b42c00d0e35440aa574da8d20d9e1d886e42edf16ce9ad4c, 0x0000000000000000000000006131b5fae19ea4f9d964eac0408e4408b66337b5], data=0x0000000000000000000000000000000000000000000000000000000000000001, blockNumber=26764695), EvmLog(address=0x02e5503dc0d4f8f94c193ae3810c92096271aa8a, topics=[0xa15b89ddfd4f8f39b42c00d0e35440aa574da8d20d9e1d886e42edf16ce9ad4c, 0x00000000000000000000000068b3465833fb72a70ecdf485e0e4c7bd8665fc45], data=0x0000000000000000000000000000000000000000000000000000000000000001, blockNumber=26764695), EvmLog(address=0x02e5503dc0d4f8f94c193ae3810c92096271aa8a, topics=[0xa15b89ddfd4f8f39b42c00d0e35440aa574da8d20d9e1d886e42edf16ce9ad4c, 0x0000000000000000000000007a250d5630b4cf539739df2c5dacb4c659f2488d], data=0x0000000000000000000000000000000000000000000000000000000000000001, blockNumber=26764695), EvmLog(address=0x02e5503dc0d4f8f94c193ae3810c92096271aa8a, topics=[0xa15b89ddfd4f8f39b42c00d0e35440aa574da8d20d9e1d886e42edf16ce9ad4c, 0x000000000000000000000000d9e1ce17f2641f24ae83637ab66a2cca9c378b9f], data=0x0000000000000000000000000000000000000000000000000000000000000001, blockNumber=26764695), EvmLog(address=0x02e5503dc0d4f8f94c193ae3810c92096271aa8a, topics=[0xa15b89ddfd4f8f39b42c00d0e35440aa574da8d20d9e1d886e42edf16ce9ad4c, 0x000000000000000000000000ba12222222228d8ba445958a75a0704d566bf2c8], data=0x0000000000000000000000000000000000000000000000000000000000000001, blockNumber=26764695), EvmLog(address=0x02e5503dc0d4f8f94c193ae3810c92096271aa8a, topics=[0xa15b89ddfd4f8f39b42c00d0e35440aa574da8d20d9e1d886e42edf16ce9ad4c, 0x000000000000000000000000bbbbbbbbbb9cc5e90e3b3af64bdaf62c37eeffcb], data=0x0000000000000000000000000000000000000000000000000000000000000001, blockNumber=26764695), EvmLog(address=0x02e5503dc0d4f8f94c193ae3810c92096271aa8a, topics=[0xa15b89ddfd4f8f39b42c00d0e35440aa574da8d20d9e1d886e42edf16ce9ad4c, 0x00000000000000000000000087870bca3f3fd6335c3f4ce8392d69350b4fa4e2], data=0x0000000000000000000000000000000000000000000000000000000000000001, blockNumber=26764695), EvmLog(address=0x02e5503dc0d4f8f94c193ae3810c92096271aa8a, topics=[0xa15b89ddfd4f8f39b42c00d0e35440aa574da8d20d9e1d886e42edf16ce9ad4c, 0x000000000000000000000000c13e21b648a5ee794902342038ff3adab66be987], data=0x0000000000000000000000000000000000000000000000000000000000000001, blockNumber=26764695)])
E2E DEPLOY RESULT executor=0x02e5503dc0d4f8f94c193ae3810c92096271aa8a bytecodeBytes=22270
]]></system-out>
  <system-err><![CDATA[]]></system-err>
</testsuite>

```

## Lint
No lint text report found.

## Last 100 log lines
```
To honour the JVM settings for this build a single-use Daemon process will be forked. For more on this, please refer to https://docs.gradle.org/9.3.1/userguide/gradle_daemon.html#sec:disabling_the_daemon in the Gradle documentation.
Daemon will be stopped at the end of the build 
Calculating task graph as no cached configuration is available for tasks: :app:testDebugUnitTest --tests app.flash.E2EProfitableTradeForkTest
> Task :app:generateDebugAssets UP-TO-DATE
> Task :app:preBuild UP-TO-DATE
> Task :app:preDebugBuild UP-TO-DATE
> Task :app:generateDebugResources
> Task :app:generateDebugBuildConfig
> Task :app:packageDebugResources
> Task :app:prepareRobolectricJars
> Task :app:mapDebugSourceSetPaths
> Task :app:javaPreCompileDebug
> Task :app:createDebugCompatibleScreenManifests
> Task :app:extractDeepLinksDebug
> Task :app:processDebugNavigationResources
> Task :app:checkDebugAarMetadata
> Task :app:compileDebugNavigationResources
> Task :app:preDebugUnitTestBuild UP-TO-DATE
> Task :app:parseDebugLocalResources
> Task :app:javaPreCompileDebugUnitTest FROM-CACHE
> Task :app:processDebugMainManifest
> Task :app:mergeDebugAssets
> Task :app:generateDebugRFile
> Task :app:mergeDebugResources
> Task :app:processDebugManifest
> Task :app:processDebugManifestForPackage
> Task :app:processDebugUnitTestManifest
> Task :app:processDebugResources
> Task :app:packageDebugUnitTestForUnitTest
> Task :app:generateDebugUnitTestConfig

> Task :app:compileDebugKotlin
w: file:///home/runner/work/PonsLaunchpad/PonsLaunchpad/app/src/main/java/app/flash/crypto/EvmCrypto.kt:89:62 Unchecked cast of 'List<<anonymous>>' to 'List<TypeReference<Type<*>>>'.
w: file:///home/runner/work/PonsLaunchpad/PonsLaunchpad/app/src/main/java/app/flash/crypto/EvmCrypto.kt:101:62 Unchecked cast of 'List<<anonymous>>' to 'List<TypeReference<Type<*>>>'.
w: file:///home/runner/work/PonsLaunchpad/PonsLaunchpad/app/src/main/java/app/flash/crypto/ExecutorDiscovery.kt:193:45 Unnecessary non-null assertion (!!) on a non-null receiver of type 'Triple<Int, String, Boolean>'.
w: file:///home/runner/work/PonsLaunchpad/PonsLaunchpad/app/src/main/java/app/flash/crypto/ExecutorDiscovery.kt:199:28 Unnecessary non-null assertion (!!) on a non-null receiver of type 'Triple<Int, String, Boolean>'.
w: file:///home/runner/work/PonsLaunchpad/PonsLaunchpad/app/src/main/java/app/flash/execution/FlashExecutionEngine.kt:634:63 Unnecessary safe call on a non-null receiver of type 'Pair<ScanOpportunity, FlashExecutionEngine.QuoteBuild>'.
w: file:///home/runner/work/PonsLaunchpad/PonsLaunchpad/app/src/main/java/app/flash/scanner/FlashScanner.kt:799:57 Elvis operator (?:) always returns the left operand of non-nullable type 'String'.
w: file:///home/runner/work/PonsLaunchpad/PonsLaunchpad/app/src/main/java/app/flash/scanner/FlashScanner.kt:989:45 Elvis operator (?:) always returns the left operand of non-nullable type 'String'.
w: file:///home/runner/work/PonsLaunchpad/PonsLaunchpad/app/src/main/java/app/flash/scanner/FlashScanner.kt:1093:13 Condition is always 'true'.
w: file:///home/runner/work/PonsLaunchpad/PonsLaunchpad/app/src/main/java/app/flash/ui/components/FlashHeader.kt:108:25 'val LocalClipboardManager: ProvidableCompositionLocal<ClipboardManager>' is deprecated. Use LocalClipboard instead which supports suspend functions.
w: file:///home/runner/work/PonsLaunchpad/PonsLaunchpad/app/src/main/java/app/flash/ui/screens/SettingsScreen.kt:141:13 'fun TextField(value: String, onValueChange: (String) -> Unit, modifier: Modifier = ..., insideMargin: DpSize = ..., colors: TextFieldColors = ..., cornerRadius: Dp = ..., label: String = ..., useLabelAsPlaceholder: Boolean = ..., enabled: Boolean = ..., readOnly: Boolean = ..., textStyle: TextStyle = ..., keyboardOptions: KeyboardOptions = ..., keyboardActions: KeyboardActions = ..., leadingIcon: ComposableFunction0<Unit>? = ..., trailingIcon: ComposableFunction0<Unit>? = ..., singleLine: Boolean = ..., maxLines: Int = ..., minLines: Int = ..., visualTransformation: VisualTransformation = ..., onTextLayout: (TextLayoutResult) -> Unit = ..., interactionSource: MutableInteractionSource? = ..., cursorBrush: Brush = ...): Unit' is deprecated. Use the TextField(state: TextFieldState, ...) overload instead. To migrate: create a TextFieldState via rememberTextFieldState(initialText) in composition or TextFieldState(initialText) in a state holder; read text from state.text and update it programmatically via state.edit { ... } or state.setTextAndPlaceCursorAtEnd(text); observe text changes for side effects via snapshotFlow { state.text }.collect { ... }; and replace onValueChange input filtering with InputTransformation, visualTransformation with OutputTransformation, singleLine/maxLines/minLines with TextFieldLineLimits, and keyboardActions with onKeyboardAction. See https://developer.android.com/develop/ui/compose/text/migrate-state-based for full migration guidance.
w: file:///home/runner/work/PonsLaunchpad/PonsLaunchpad/app/src/main/java/app/flash/ui/screens/SettingsScreen.kt:304:13 'fun TextField(value: String, onValueChange: (String) -> Unit, modifier: Modifier = ..., insideMargin: DpSize = ..., colors: TextFieldColors = ..., cornerRadius: Dp = ..., label: String = ..., useLabelAsPlaceholder: Boolean = ..., enabled: Boolean = ..., readOnly: Boolean = ..., textStyle: TextStyle = ..., keyboardOptions: KeyboardOptions = ..., keyboardActions: KeyboardActions = ..., leadingIcon: ComposableFunction0<Unit>? = ..., trailingIcon: ComposableFunction0<Unit>? = ..., singleLine: Boolean = ..., maxLines: Int = ..., minLines: Int = ..., visualTransformation: VisualTransformation = ..., onTextLayout: (TextLayoutResult) -> Unit = ..., interactionSource: MutableInteractionSource? = ..., cursorBrush: Brush = ...): Unit' is deprecated. Use the TextField(state: TextFieldState, ...) overload instead. To migrate: create a TextFieldState via rememberTextFieldState(initialText) in composition or TextFieldState(initialText) in a state holder; read text from state.text and update it programmatically via state.edit { ... } or state.setTextAndPlaceCursorAtEnd(text); observe text changes for side effects via snapshotFlow { state.text }.collect { ... }; and replace onValueChange input filtering with InputTransformation, visualTransformation with OutputTransformation, singleLine/maxLines/minLines with TextFieldLineLimits, and keyboardActions with onKeyboardAction. See https://developer.android.com/develop/ui/compose/text/migrate-state-based for full migration guidance.
w: file:///home/runner/work/PonsLaunchpad/PonsLaunchpad/app/src/main/java/app/flash/ui/screens/SettingsScreen.kt:305:13 'fun TextField(value: String, onValueChange: (String) -> Unit, modifier: Modifier = ..., insideMargin: DpSize = ..., colors: TextFieldColors = ..., cornerRadius: Dp = ..., label: String = ..., useLabelAsPlaceholder: Boolean = ..., enabled: Boolean = ..., readOnly: Boolean = ..., textStyle: TextStyle = ..., keyboardOptions: KeyboardOptions = ..., keyboardActions: KeyboardActions = ..., leadingIcon: ComposableFunction0<Unit>? = ..., trailingIcon: ComposableFunction0<Unit>? = ..., singleLine: Boolean = ..., maxLines: Int = ..., minLines: Int = ..., visualTransformation: VisualTransformation = ..., onTextLayout: (TextLayoutResult) -> Unit = ..., interactionSource: MutableInteractionSource? = ..., cursorBrush: Brush = ...): Unit' is deprecated. Use the TextField(state: TextFieldState, ...) overload instead. To migrate: create a TextFieldState via rememberTextFieldState(initialText) in composition or TextFieldState(initialText) in a state holder; read text from state.text and update it programmatically via state.edit { ... } or state.setTextAndPlaceCursorAtEnd(text); observe text changes for side effects via snapshotFlow { state.text }.collect { ... }; and replace onValueChange input filtering with InputTransformation, visualTransformation with OutputTransformation, singleLine/maxLines/minLines with TextFieldLineLimits, and keyboardActions with onKeyboardAction. See https://developer.android.com/develop/ui/compose/text/migrate-state-based for full migration guidance.
w: file:///home/runner/work/PonsLaunchpad/PonsLaunchpad/app/src/main/java/app/flash/ui/screens/SettingsScreen.kt:306:13 'fun TextField(value: String, onValueChange: (String) -> Unit, modifier: Modifier = ..., insideMargin: DpSize = ..., colors: TextFieldColors = ..., cornerRadius: Dp = ..., label: String = ..., useLabelAsPlaceholder: Boolean = ..., enabled: Boolean = ..., readOnly: Boolean = ..., textStyle: TextStyle = ..., keyboardOptions: KeyboardOptions = ..., keyboardActions: KeyboardActions = ..., leadingIcon: ComposableFunction0<Unit>? = ..., trailingIcon: ComposableFunction0<Unit>? = ..., singleLine: Boolean = ..., maxLines: Int = ..., minLines: Int = ..., visualTransformation: VisualTransformation = ..., onTextLayout: (TextLayoutResult) -> Unit = ..., interactionSource: MutableInteractionSource? = ..., cursorBrush: Brush = ...): Unit' is deprecated. Use the TextField(state: TextFieldState, ...) overload instead. To migrate: create a TextFieldState via rememberTextFieldState(initialText) in composition or TextFieldState(initialText) in a state holder; read text from state.text and update it programmatically via state.edit { ... } or state.setTextAndPlaceCursorAtEnd(text); observe text changes for side effects via snapshotFlow { state.text }.collect { ... }; and replace onValueChange input filtering with InputTransformation, visualTransformation with OutputTransformation, singleLine/maxLines/minLines with TextFieldLineLimits, and keyboardActions with onKeyboardAction. See https://developer.android.com/develop/ui/compose/text/migrate-state-based for full migration guidance.
w: file:///home/runner/work/PonsLaunchpad/PonsLaunchpad/app/src/main/java/app/flash/ui/screens/SettingsScreen.kt:370:17 'fun TextField(value: String, onValueChange: (String) -> Unit, modifier: Modifier = ..., insideMargin: DpSize = ..., colors: TextFieldColors = ..., cornerRadius: Dp = ..., label: String = ..., useLabelAsPlaceholder: Boolean = ..., enabled: Boolean = ..., readOnly: Boolean = ..., textStyle: TextStyle = ..., keyboardOptions: KeyboardOptions = ..., keyboardActions: KeyboardActions = ..., leadingIcon: ComposableFunction0<Unit>? = ..., trailingIcon: ComposableFunction0<Unit>? = ..., singleLine: Boolean = ..., maxLines: Int = ..., minLines: Int = ..., visualTransformation: VisualTransformation = ..., onTextLayout: (TextLayoutResult) -> Unit = ..., interactionSource: MutableInteractionSource? = ..., cursorBrush: Brush = ...): Unit' is deprecated. Use the TextField(state: TextFieldState, ...) overload instead. To migrate: create a TextFieldState via rememberTextFieldState(initialText) in composition or TextFieldState(initialText) in a state holder; read text from state.text and update it programmatically via state.edit { ... } or state.setTextAndPlaceCursorAtEnd(text); observe text changes for side effects via snapshotFlow { state.text }.collect { ... }; and replace onValueChange input filtering with InputTransformation, visualTransformation with OutputTransformation, singleLine/maxLines/minLines with TextFieldLineLimits, and keyboardActions with onKeyboardAction. See https://developer.android.com/develop/ui/compose/text/migrate-state-based for full migration guidance.
w: file:///home/runner/work/PonsLaunchpad/PonsLaunchpad/app/src/main/java/app/flash/ui/screens/WalletScreen.kt:47:21 'val LocalClipboardManager: ProvidableCompositionLocal<ClipboardManager>' is deprecated. Use LocalClipboard instead which supports suspend functions.
w: file:///home/runner/work/PonsLaunchpad/PonsLaunchpad/app/src/main/java/app/flash/ui/screens/WalletScreen.kt:218:17 'fun TextField(value: String, onValueChange: (String) -> Unit, modifier: Modifier = ..., insideMargin: DpSize = ..., colors: TextFieldColors = ..., cornerRadius: Dp = ..., label: String = ..., useLabelAsPlaceholder: Boolean = ..., enabled: Boolean = ..., readOnly: Boolean = ..., textStyle: TextStyle = ..., keyboardOptions: KeyboardOptions = ..., keyboardActions: KeyboardActions = ..., leadingIcon: ComposableFunction0<Unit>? = ..., trailingIcon: ComposableFunction0<Unit>? = ..., singleLine: Boolean = ..., maxLines: Int = ..., minLines: Int = ..., visualTransformation: VisualTransformation = ..., onTextLayout: (TextLayoutResult) -> Unit = ..., interactionSource: MutableInteractionSource? = ..., cursorBrush: Brush = ...): Unit' is deprecated. Use the TextField(state: TextFieldState, ...) overload instead. To migrate: create a TextFieldState via rememberTextFieldState(initialText) in composition or TextFieldState(initialText) in a state holder; read text from state.text and update it programmatically via state.edit { ... } or state.setTextAndPlaceCursorAtEnd(text); observe text changes for side effects via snapshotFlow { state.text }.collect { ... }; and replace onValueChange input filtering with InputTransformation, visualTransformation with OutputTransformation, singleLine/maxLines/minLines with TextFieldLineLimits, and keyboardActions with onKeyboardAction. See https://developer.android.com/develop/ui/compose/text/migrate-state-based for full migration guidance.
w: file:///home/runner/work/PonsLaunchpad/PonsLaunchpad/app/src/main/java/app/flash/ui/screens/WalletScreen.kt:219:17 'fun TextField(value: String, onValueChange: (String) -> Unit, modifier: Modifier = ..., insideMargin: DpSize = ..., colors: TextFieldColors = ..., cornerRadius: Dp = ..., label: String = ..., useLabelAsPlaceholder: Boolean = ..., enabled: Boolean = ..., readOnly: Boolean = ..., textStyle: TextStyle = ..., keyboardOptions: KeyboardOptions = ..., keyboardActions: KeyboardActions = ..., leadingIcon: ComposableFunction0<Unit>? = ..., trailingIcon: ComposableFunction0<Unit>? = ..., singleLine: Boolean = ..., maxLines: Int = ..., minLines: Int = ..., visualTransformation: VisualTransformation = ..., onTextLayout: (TextLayoutResult) -> Unit = ..., interactionSource: MutableInteractionSource? = ..., cursorBrush: Brush = ...): Unit' is deprecated. Use the TextField(state: TextFieldState, ...) overload instead. To migrate: create a TextFieldState via rememberTextFieldState(initialText) in composition or TextFieldState(initialText) in a state holder; read text from state.text and update it programmatically via state.edit { ... } or state.setTextAndPlaceCursorAtEnd(text); observe text changes for side effects via snapshotFlow { state.text }.collect { ... }; and replace onValueChange input filtering with InputTransformation, visualTransformation with OutputTransformation, singleLine/maxLines/minLines with TextFieldLineLimits, and keyboardActions with onKeyboardAction. See https://developer.android.com/develop/ui/compose/text/migrate-state-based for full migration guidance.
w: file:///home/runner/work/PonsLaunchpad/PonsLaunchpad/app/src/main/java/app/flash/ui/screens/WalletScreen.kt:276:17 'fun TextField(value: String, onValueChange: (String) -> Unit, modifier: Modifier = ..., insideMargin: DpSize = ..., colors: TextFieldColors = ..., cornerRadius: Dp = ..., label: String = ..., useLabelAsPlaceholder: Boolean = ..., enabled: Boolean = ..., readOnly: Boolean = ..., textStyle: TextStyle = ..., keyboardOptions: KeyboardOptions = ..., keyboardActions: KeyboardActions = ..., leadingIcon: ComposableFunction0<Unit>? = ..., trailingIcon: ComposableFunction0<Unit>? = ..., singleLine: Boolean = ..., maxLines: Int = ..., minLines: Int = ..., visualTransformation: VisualTransformation = ..., onTextLayout: (TextLayoutResult) -> Unit = ..., interactionSource: MutableInteractionSource? = ..., cursorBrush: Brush = ...): Unit' is deprecated. Use the TextField(state: TextFieldState, ...) overload instead. To migrate: create a TextFieldState via rememberTextFieldState(initialText) in composition or TextFieldState(initialText) in a state holder; read text from state.text and update it programmatically via state.edit { ... } or state.setTextAndPlaceCursorAtEnd(text); observe text changes for side effects via snapshotFlow { state.text }.collect { ... }; and replace onValueChange input filtering with InputTransformation, visualTransformation with OutputTransformation, singleLine/maxLines/minLines with TextFieldLineLimits, and keyboardActions with onKeyboardAction. See https://developer.android.com/develop/ui/compose/text/migrate-state-based for full migration guidance.
w: file:///home/runner/work/PonsLaunchpad/PonsLaunchpad/app/src/main/java/app/flash/ui/screens/WalletScreen.kt:282:17 'fun TextField(value: String, onValueChange: (String) -> Unit, modifier: Modifier = ..., insideMargin: DpSize = ..., colors: TextFieldColors = ..., cornerRadius: Dp = ..., label: String = ..., useLabelAsPlaceholder: Boolean = ..., enabled: Boolean = ..., readOnly: Boolean = ..., textStyle: TextStyle = ..., keyboardOptions: KeyboardOptions = ..., keyboardActions: KeyboardActions = ..., leadingIcon: ComposableFunction0<Unit>? = ..., trailingIcon: ComposableFunction0<Unit>? = ..., singleLine: Boolean = ..., maxLines: Int = ..., minLines: Int = ..., visualTransformation: VisualTransformation = ..., onTextLayout: (TextLayoutResult) -> Unit = ..., interactionSource: MutableInteractionSource? = ..., cursorBrush: Brush = ...): Unit' is deprecated. Use the TextField(state: TextFieldState, ...) overload instead. To migrate: create a TextFieldState via rememberTextFieldState(initialText) in composition or TextFieldState(initialText) in a state holder; read text from state.text and update it programmatically via state.edit { ... } or state.setTextAndPlaceCursorAtEnd(text); observe text changes for side effects via snapshotFlow { state.text }.collect { ... }; and replace onValueChange input filtering with InputTransformation, visualTransformation with OutputTransformation, singleLine/maxLines/minLines with TextFieldLineLimits, and keyboardActions with onKeyboardAction. See https://developer.android.com/develop/ui/compose/text/migrate-state-based for full migration guidance.
w: file:///home/runner/work/PonsLaunchpad/PonsLaunchpad/app/src/main/java/app/flash/ui/screens/WalletScreen.kt:288:17 'fun TextField(value: String, onValueChange: (String) -> Unit, modifier: Modifier = ..., insideMargin: DpSize = ..., colors: TextFieldColors = ..., cornerRadius: Dp = ..., label: String = ..., useLabelAsPlaceholder: Boolean = ..., enabled: Boolean = ..., readOnly: Boolean = ..., textStyle: TextStyle = ..., keyboardOptions: KeyboardOptions = ..., keyboardActions: KeyboardActions = ..., leadingIcon: ComposableFunction0<Unit>? = ..., trailingIcon: ComposableFunction0<Unit>? = ..., singleLine: Boolean = ..., maxLines: Int = ..., minLines: Int = ..., visualTransformation: VisualTransformation = ..., onTextLayout: (TextLayoutResult) -> Unit = ..., interactionSource: MutableInteractionSource? = ..., cursorBrush: Brush = ...): Unit' is deprecated. Use the TextField(state: TextFieldState, ...) overload instead. To migrate: create a TextFieldState via rememberTextFieldState(initialText) in composition or TextFieldState(initialText) in a state holder; read text from state.text and update it programmatically via state.edit { ... } or state.setTextAndPlaceCursorAtEnd(text); observe text changes for side effects via snapshotFlow { state.text }.collect { ... }; and replace onValueChange input filtering with InputTransformation, visualTransformation with OutputTransformation, singleLine/maxLines/minLines with TextFieldLineLimits, and keyboardActions with onKeyboardAction. See https://developer.android.com/develop/ui/compose/text/migrate-state-based for full migration guidance.
w: file:///home/runner/work/PonsLaunchpad/PonsLaunchpad/app/src/main/java/app/flash/util/CrashReporter.kt:36:44 Unnecessary safe call on a non-null receiver of type 'Thread'.

> Task :app:processDebugJavaRes
> Task :app:compileDebugJavaWithJavac
> Task :app:bundleDebugClassesToCompileJar
> Task :app:bundleDebugClassesToRuntimeJar

> Task :app:compileDebugUnitTestKotlin
w: file:///home/runner/work/PonsLaunchpad/PonsLaunchpad/app/src/test/java/app/flash/E2EProfitableTradeForkTest.kt:175:39 Unnecessary non-null assertion (!!) on a non-null receiver of type 'String'.
w: file:///home/runner/work/PonsLaunchpad/PonsLaunchpad/app/src/test/java/app/flash/E2EProfitableTradeForkTest.kt:184:42 Unnecessary non-null assertion (!!) on a non-null receiver of type 'Deal'.
w: file:///home/runner/work/PonsLaunchpad/PonsLaunchpad/app/src/test/java/app/flash/E2EProfitableTradeForkTest.kt:184:49 Unnecessary non-null assertion (!!) on a non-null receiver of type 'ScanOpportunity'.
w: file:///home/runner/work/PonsLaunchpad/PonsLaunchpad/app/src/test/java/app/flash/E2EProfitableTradeForkTest.kt:272:47 Unnecessary non-null assertion (!!) on a non-null receiver of type 'String'.
w: file:///home/runner/work/PonsLaunchpad/PonsLaunchpad/app/src/test/java/app/flash/E2EProfitableTradeForkTest.kt:309:40 Check for instance is always 'false'. This will become an error in language version 2.4. See https://youtrack.jetbrains.com/issue/KTLC-365.
w: file:///home/runner/work/PonsLaunchpad/PonsLaunchpad/app/src/test/java/app/flash/FlashStrategyBuilderTest.kt:86:36 Unnecessary non-null assertion (!!) on a non-null receiver of type 'String'.
w: file:///home/runner/work/PonsLaunchpad/PonsLaunchpad/app/src/test/java/app/flash/ForkGreenExecutor.kt:153:53 Condition is always 'true'.
w: file:///home/runner/work/PonsLaunchpad/PonsLaunchpad/app/src/test/java/app/flash/PonsFlashRobolectricUiTest.kt:74:31 'fun <reified A : ComponentActivity> createAndroidComposeRule(effectContext: CoroutineContext = ...): AndroidComposeTestRule<ActivityScenarioRule<A>, A>' is deprecated. Use `androidx.compose.ui.test.junit4.v2.createAndroidComposeRule` instead. The v2 APIs use StandardTestDispatcher instead of UnconfinedTestDispatcher, which aligns with standard coroutine behavior by queuing tasks rather than executing them immediately. Tests relying on immediate execution may require explicit synchronization. Please refer to the migration guide for more details.
w: file:///home/runner/work/PonsLaunchpad/PonsLaunchpad/app/src/test/java/app/flash/PonsFlashRobolectricUiTest.kt:440:23 'fun createComposeRule(effectContext: CoroutineContext = ...): ComposeContentTestRule' is deprecated. Use `androidx.compose.ui.test.junit4.v2.createComposeRule` instead. The v2 APIs use StandardTestDispatcher instead of UnconfinedTestDispatcher, which aligns with standard coroutine behavior by queuing tasks rather than executing them immediately. Tests relying on immediate execution may require explicit synchronization. Please refer to the migration guide for more details.
w: file:///home/runner/work/PonsLaunchpad/PonsLaunchpad/app/src/test/java/app/flash/SpeedProofTest.kt:194:40 Check for instance is always 'false'. This will become an error in language version 2.4. See https://youtrack.jetbrains.com/issue/KTLC-365.

> Task :app:compileDebugUnitTestJavaWithJavac NO-SOURCE
> Task :app:processDebugUnitTestJavaRes
> Task :app:testDebugUnitTest

E2EProfitableTradeForkTest > scannerFindsGreenAndPipelineLandsProfitOnBaseFork FAILED
    java.lang.AssertionError at E2EProfitableTradeForkTest.kt:63

1 test completed, 1 failed

> Task :app:testDebugUnitTest FAILED
gradle/actions: Writing build results to /home/runner/work/_temp/.gradle-actions/build-results/__run_3-1798894684846.json

[Incubating] Problems report is available at: file:///home/runner/work/PonsLaunchpad/PonsLaunchpad/build/reports/problems/problems-report.html

FAILURE: Build failed with an exception.

* What went wrong:
Execution failed for task ':app:testDebugUnitTest'.
> There were failing tests. See the report at: file:///home/runner/work/PonsLaunchpad/PonsLaunchpad/app/build/reports/tests/testDebugUnitTest/index.html

* Try:
> Run with --scan to get full insights from a Build Scan (powered by Develocity).

BUILD FAILED in 6m 3s
31 actionable tasks: 30 executed, 1 from cache
Configuration cache entry stored.
```
