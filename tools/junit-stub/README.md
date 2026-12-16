# Offline JUnit stub for typechecking tests

The app's test files import `org.junit.*`. Those classes come from the Gradle test configuration, so a sandbox that
runs only the Kotlin compiler over a named file set has no `org.junit` on the classpath and every test file fails with
`unresolved reference 'Before'`, or, worse, with `cannot import on demand from object 'Assert'` when a Kotlin object is
used as a stand-in.

This directory is a Java stand-in for the JUnit 4 declarations the tests use. It is for typechecking a test file
offline, and its assertions now throw.

Every assertion here throws `AssertionError` when it does not hold, with JUnit's message shape. That matters: the bodies
used to be empty, so a test compiled against this stub and then run reported a pass on a false assertion, and a lane that
said "tests pass locally" through it gave a number that proved nothing. A stub that cannot fail is worse than no stub.

There is still no runner in this directory. A test compiled against it runs only if something runs it, and CI remains the
gate for anything that matters: this file makes a local run honest, not sufficient.

## Files

- `org/junit/Test.java` - the annotation, with `expected()` taking a `Throwable` subclass, so
  `@Test(expected = IllegalArgumentException::class)` compiles.
- `org/junit/Before.java` - the annotation.
- `org/junit/Assert.java` - a class with static methods, which is what makes `import org.junit.Assert.*` resolve.
  Every member exists with and without the leading `String message` form, because the message form is the whole point
  of using it and a missing overload would force a test to drop its message instead:

  - `assertTrue`, `assertFalse` - `boolean`.
  - `assertEquals` - `double` with delta, `Object`, `long`.
  - `assertNotEquals` - `Object`, `long`, `double` with delta.
  - `assertSame`, `assertNotSame` - `Object`.
  - `assertArrayEquals` - `Object[]`; `double[]` and `float[]` with and without delta; `long[]`, `int[]`, `short[]`,
    `byte[]`, `char[]`, `boolean[]`.
  - `assertNull`, `assertNotNull` - `Object`.
  - `fail(String)`.

  There is no runner, no `assertThat`, no hamcrest `Matcher`, and no `Assume`. A test that needs one of those needs a
  member added here first.

## Use it: pass the `.java` files to the Kotlin compiler

This is the documented path. It needs no `javac` and no jar: the Kotlin compiler compiles the `.java` files it is
given together with the Kotlin sources, so the test file sees `org.junit` in the same compilation.

    STDLIB=$(find ~/.gradle -name 'kotlin-stdlib-2.4.10.jar' | head -1)
    COMPILER=$(find ~/.gradle -name "kotlin-compiler-embeddable-2.4.21.jar" | head -1)
    ANN=$(find ~/.gradle -name 'annotations-13.0.jar' | head -1)
    CORO=$(find ~/.gradle -name 'kotlinx-coroutines-core-jvm-1.10.2.jar' | head -1)
    ANDROID=/tmp/asdk/platforms/android-36/android.jar

    java -cp "$COMPILER:$STDLIB:$CORO:$ANN" org.jetbrains.kotlin.cli.jvm.K2JVMCompiler \
      -no-stdlib -nowarn -classpath "$ANDROID:$STDLIB:$ANN:$CORO" \
      -d /tmp/out <your source files> <the test file> tools/junit-stub/org/junit/*.java

## Or compile the stub once and put it on the classpath

`javac` is not on `PATH` in the offline sandbox; a JDK 21 is at `/tmp/jdk21/bin/javac` (the `java` on `PATH` is 11, and
the Kotlin compiler here runs on 11 fine).

    /tmp/jdk21/bin/javac -d /tmp/jstub/classes tools/junit-stub/org/junit/*.java

then add `/tmp/jstub/classes` to `-classpath` and leave the `.java` files off the command line.
