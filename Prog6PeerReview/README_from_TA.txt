BVH peer review

Your two independent assignments are in 00 and 01. Treat each JAR as a separate
project: both contain classes in package assignment, so never put both JARs on
the same classpath. A PENDING.txt means the TA is waiting for that submission.

Use Java 11 or newer. Open a terminal inside 00 (then repeat for 01).

Run the author's GUI:
    java -jar BVH.jar
or:
    java -cp BVH.jar assignment.GUI
The GUI requires a graphical desktop. Its initial scene depends on the author.

Compile your own test, which imports assignment.* and calls its public API:
    javac -cp BVH.jar -d test-bin YourTest.java
Run it on macOS/Linux:
    java -cp "BVH.jar:test-bin" YourTest
Run it on Windows:
    java -cp "BVH.jar;test-bin" YourTest
For a test with package assignment, run assignment.YourTest instead.
Keep the author's source/classes out of your test project to avoid accidentally
testing a different implementation. javap -classpath BVH.jar assignment.BVH
shows the API. Public class and member names are preserved; private helpers may
be renamed. Reflection on private implementation names is not supported.

JUnit example (use your course's JUnit console standalone JAR):
    javac -cp "BVH.jar:junit-platform-console-standalone-1.10.0.jar" -d test-bin YourTest.java
    java -jar junit-platform-console-standalone-1.10.0.jar execute --class-path "BVH.jar:test-bin" --scan-class-path
On Windows replace classpath colons with semicolons.

Keep your review and tests labeled 00 or 01 and submit through the TA's chosen
submission process. Use the folder number and slot; do not guess the author.
An example standalone test is supplied alongside these instructions.
