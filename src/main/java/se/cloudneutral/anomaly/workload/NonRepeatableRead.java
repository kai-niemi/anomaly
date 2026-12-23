package se.cloudneutral.anomaly.workload;

import java.math.BigDecimal;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentSkipListSet;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.atomic.AtomicInteger;

import org.springframework.dao.OptimisticLockingFailureException;

import se.cloudneutral.anomaly.model.Account;
import se.cloudneutral.anomaly.model.Settings;
import se.cloudneutral.anomaly.repository.AccountRepository;
import se.cloudneutral.anomaly.transaction.TransactionWrapper;
import se.cloudneutral.anomaly.util.AnsiConsole;
import se.cloudneutral.anomaly.util.AsciiArt;

@WorkloadTitle("P2 non-repeatable / fuzzy read anomaly")
public class NonRepeatableRead extends AbstractAnomalyWorkload {
    private Collection<Account> accountSelection = List.of();

    private final int repeatedReads = 10;

    // Readers record into the same per-account set concurrently, so the sets must be thread safe too:
    // concurrent TreeSet.addAll calls corrupted the tree (verify() then looped until out of memory)
    private final Map<Account.Id, Set<BigDecimal>> anomalies = new ConcurrentHashMap<>();

    private final AtomicInteger reads = new AtomicInteger();

    private final AtomicInteger writes = new AtomicInteger();

    public NonRepeatableRead(AccountRepository accountRepository, Settings settings) {
        super(accountRepository, settings);
    }

    @Override
    public void prepare(AnsiConsole console) {
        accountSelection = accountRepository.findAccounts(settings.getSelection(), settings.isRandomSelection());
        if (accountSelection.isEmpty()) {
            throw new InitializationException("No accounts found!");
        }
        console.green("Account selection: %s".formatted(accountSelection.size()));
    }

    @Override
    public List<Duration> execute(TransactionWrapper transactionWrapper) {
        if (ThreadLocalRandom.current().nextDouble(1.00) < settings.getReadWriteRatio()) {
            reads.incrementAndGet();
            return readRows(transactionWrapper);
        }
        writes.incrementAndGet();
        return writeRows(transactionWrapper);
    }

    private List<Duration> readRows(TransactionWrapper transactionSupplier) {
        final Map<Account.Id, List<BigDecimal>> balanceObservations = new LinkedHashMap<>();
        final List<Duration> durations = new ArrayList<>();

        // Within the same transaction, all reads must return the same value otherwise its a P2 anomaly
        transactionSupplier.execute(status -> {
            // Clear previous observation on retries
            balanceObservations.clear();

            accountSelection.forEach(a -> {
                Integer firstVersion = null;
                for (int i = 0; i < repeatedReads; i++) {
                    Account account = accountRepository.findAccountById(a.getId(), settings.getLockType());
                    if (firstVersion == null) {
                        firstVersion = account.getVersion();
                    } else if (settings.isOptimisticLocking()
                               && !Objects.equals(firstVersion, account.getVersion())) {
                        // Optimistic reader: writers bump the version, so a changed version means
                        // the row changed between reads. Roll back and retry the whole read.
                        throw new OptimisticLockingFailureException("Account %s changed during read (version %d -> %d)"
                                .formatted(a.getId(), firstVersion, account.getVersion()));
                    }
                    balanceObservations.computeIfAbsent(a.getId(), x -> new ArrayList<>())
                            .add(account.getBalance());
                }
            });
            return null;
        }, durations::addAll);

        // Sum up for reporting where all observations of more than one balance is a fuzzy read
        balanceObservations.forEach((id, balances) -> {
            List<BigDecimal> distinctValues = balances
                    .stream()
                    .distinct()
                    .toList();
            if (distinctValues.size() != 1) {
                anomalies.computeIfAbsent(id, x -> new ConcurrentSkipListSet<>()).addAll(distinctValues);
            }
        });

        return durations;
    }

    private List<Duration> writeRows(TransactionWrapper transactionWrapper) {
        final List<Duration> durations = new ArrayList<>();

        transactionWrapper.execute(status -> {
            // Increment in the database (balance = balance + 1, version = version + 1) rather than
            // writing back the shared, cached account objects. Rows are visited in the same order
            // as the readers, which avoids lock-order deadlocks.
            accountSelection.forEach(a -> accountRepository.addBalance(a.getId(), BigDecimal.ONE));
            return null;
        }, durations::addAll);

        return durations;
    }

    @Override
    public Verification verify(AnsiConsole console) {
        anomalies.forEach((id, balances) ->
                console.red("Observed non-repeatable values for key %s: %s".formatted(id, balances)));

        console.green("Total reads: %d".formatted(reads.get()));
        console.green("Total writes: %d".formatted(writes.get()));

        if (anomalies.isEmpty()) {
            console.green("You are good! %s".formatted(AsciiArt.happy()));
            console.green("To observe anomalies, try read-committed without locking");
            return Verification.consistent("No non-repeatable reads in %d reads".formatted(reads.get()));
        }
        console.red("Observed %d accounts returning non-repeatable reads! %s"
                .formatted(anomalies.size(), AsciiArt.flipTableRoughly()));
        console.red(
                "To avoid anomalies, try read-committed with for-share locking or higher isolation");
        return new Verification(anomalies.size(), "%d accounts returned non-repeatable reads"
                .formatted(anomalies.size()));
    }
}

