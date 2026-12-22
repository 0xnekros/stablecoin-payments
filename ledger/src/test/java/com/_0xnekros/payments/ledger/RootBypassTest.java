package com._0xnekros.payments.ledger;

import static org.junit.jupiter.api.Assertions.*;

import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.stream.Collectors;
import javax.tools.Diagnostic;
import javax.tools.DiagnosticCollector;
import javax.tools.JavaCompiler;
import javax.tools.JavaFileObject;
import javax.tools.SimpleJavaFileObject;
import javax.tools.ToolProvider;
import org.junit.jupiter.api.Test;

/*
 * T7: proves that code OUTSIDE this package can't get past the Transfer root.
 *
 * Each snippet below is compiled at test time as the body of a method in another package,
 * com._0xnekros.payments.ledger.outside, against your compiled classes. (A sub-package is a different
 * package in Java: it gets no package-private access.)
 *
 * The harness, given: CONTROL must compile, which proves the compiler sees your classes. Each
 * bypass attempt must FAIL, and fail only with access errors ("is not public", "has private
 * access"). A typo fails too, with "cannot find symbol", and would pass a naive test without
 * proving anything. That's the trap this harness rejects.
 *
 * Variables in scope for every snippet:  TransferId id;  List<Entry> entries;  Entry extra;
 *
 * TODO(T7): replace the two TODO strings with real attempts against YOUR Transfer:
 *   1. create a Transfer without going through the root's checks, or reach the factory/draft
 *      methods from outside the package
 *   2. change a transfer's entries or status from outside after it exists
 * Add more attempts if your design has more ways in. Then make them all fail for the right reason.
 */
class RootBypassTest {

    static final String CONTROL = """
            Money m = Money.ofMinor(1, Currency.USDC);
            Entry e = Entry.debit(AccountId.newId(), m);
            """;

    static final List<String> BYPASS_ATTEMPTS = List.of(
            "new Transfer(id, entries, TransferStatus.POSTED, TransferType.DEPOSIT, java.util.Optional.empty(), java.util.Optional.empty());",
            "Transfer.Builder builder = Transfer.builder(id); entries.forEach(builder::add); builder.post();"
    );

    @Test
    void control_snippet_compiles() {
        Result r = compile(CONTROL);
        assertTrue(r.ok, "the control snippet must compile, or the harness proves nothing:\n" + r.messages());
    }

    @Test
    void every_bypass_attempt_fails_with_an_access_error() {
        assertTrue(BYPASS_ATTEMPTS.size() >= 2, "at least two attempts");
        for (int i = 0; i < BYPASS_ATTEMPTS.size(); i++) {
            String attempt = BYPASS_ATTEMPTS.get(i);
            assertFalse(attempt.startsWith("TODO"), "fill in BYPASS_ATTEMPTS for your design (T7)");
            Result r = compile(attempt);
            System.out.println("attempt " + (i + 1) + ": " + attempt.strip() + "\n" + r.messages());
            assertFalse(r.ok, "attempt " + (i + 1) + " COMPILED: outside code got past the root:\n" + attempt);
            List<Diagnostic<? extends JavaFileObject>> wrong = r.errors().stream()
                    .filter(d -> !isAccessError(d)).toList();
            assertTrue(wrong.isEmpty(), "attempt " + (i + 1) + " failed for the WRONG reason (fix the snippet"
                    + " so the only errors are access errors):\n" + r.messages());
        }
    }

    // ---------- harness ----------

    static boolean isAccessError(Diagnostic<?> d) {
        // javac codes: compiler.err.report.access ("has private access"),
        // compiler.err.not.def.public.cant.access ("is not public ... cannot be accessed from outside package")
        return d.getCode().contains("access");
    }

    record Result(boolean ok, List<Diagnostic<? extends JavaFileObject>> diagnostics) {
        List<Diagnostic<? extends JavaFileObject>> errors() {
            return diagnostics.stream().filter(d -> d.getKind() == Diagnostic.Kind.ERROR).toList();
        }

        String messages() {
            return diagnostics.stream()
                    .map(d -> "    [" + d.getCode() + "] " + d.getMessage(Locale.ROOT))
                    .collect(Collectors.joining("\n"));
        }
    }

    static Result compile(String body) {
        String source = """
                package com._0xnekros.payments.ledger.outside;

                import com._0xnekros.payments.ledger.*;
                import java.util.List;

                class Attempt {
                    void run(TransferId id, List<Entry> entries, Entry extra) {
                %s
                    }
                }
                """.formatted(body);
        JavaCompiler javac = ToolProvider.getSystemJavaCompiler();
        assertNotNull(javac, "no compiler in the test JVM: tests must run on a JDK, not a JRE");
        try {
            String classes = Path.of(Money.class.getProtectionDomain().getCodeSource().getLocation().toURI()).toString();
            Path out = Files.createTempDirectory("bypass");
            JavaFileObject file = new SimpleJavaFileObject(URI.create("string:///Attempt.java"), JavaFileObject.Kind.SOURCE) {
                @Override
                public CharSequence getCharContent(boolean ignoreEncodingErrors) {
                    return source;
                }
            };
            DiagnosticCollector<JavaFileObject> diags = new DiagnosticCollector<>();
            boolean ok = javac.getTask(null, null, diags,
                    List.of("-classpath", classes, "-d", out.toString(), "-proc:none"), null, List.of(file)).call();
            return new Result(ok, diags.getDiagnostics());
        } catch (Exception e) {
            throw new AssertionError(e);
        }
    }
}
