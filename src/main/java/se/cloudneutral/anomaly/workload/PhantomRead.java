package se.cloudneutral.anomaly.workload;

import java.math.BigDecimal;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentSkipListSet;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.IntStream;

import se.cloudneutral.anomaly.model.Account;
import se.cloudneutral.anomaly.model.Settings;
import se.cloudneutral.anomaly.repository.AccountRepository;
import se.cloudneutral.anomaly.transaction.TransactionWrapper;
import se.cloudneutral.anomaly.util.AsciiArt;
import se.cloudneutral.anomaly.util.RandomData;

@WorkloadTitle("P3 phantom read anomaly")
public class PhantomRead extends AbstractAnomalyWorkload {
    private Collection<Account> accountSelection;

    private final int repeatedReads = 10;

    // Readers record into the same per-account set concurrently, so the sets must be thread safe too:
    // concurrent TreeSet.addAll calls corrupted the tree (verify() then looped until out of memory)
    private final Map<Long, Set<Integer>> anomalies = new ConcurrentHashMap<>();

    private final AtomicInteger selects = new AtomicInteger();

    private final AtomicInteger inserts = new AtomicInteger();

    private final AtomicInteger deletes = new AtomicInteger();

    private final AtomicInteger deletedRows = new AtomicInteger();

    public PhantomRead(AccountRepository accountRepository, Settings settings) {
        super(accountRepository, settings);
        if (settings.isOptimisticLocking()) {
            // Version checks guard rows that exist: they can't detect rows inserted into
            // (or deleted from) the predicate range, which is what a phantom is
            throw new InitializationException("Lock type compare_and_set is not applicable to phantom reads: "
                                              + "row versions can't detect inserted or deleted rows");
        }
    }

    @Override
    public Preparation prepare() {
        accountSelection = accountRepository.findAccounts(settings.getSelection(), settings.isRandomSelection());
        if (accountSelection.isEmpty()) {
            throw new InitializationException("No accounts found!");
        }
        return Preparation.withDetails(List.of(
                "Account selection: %s".formatted(accountSelection.size())
        ));
    }

    @Override
    public List<Duration> execute(TransactionWrapper transactionWrapper) {
        // Let's roll with 10% writes
        if (ThreadLocalRandom.current().nextDouble(1.00) < settings.getReadWriteRatio()) {
            selects.incrementAndGet();
            return selectRows(transactionWrapper);
        }

        if (ThreadLocalRandom.current().nextDouble(1.00) < .50) {
            inserts.incrementAndGet();
            return createRows(transactionWrapper);
        }

        deletes.incrementAndGet();
        return deleteRows(transactionWrapper);
    }

    private List<Duration> selectRows(TransactionWrapper transactionWrapper) {
        final Map<Long, List<Integer>> observations = new LinkedHashMap<>();

        // Within the same transaction, all reads must return the same value otherwise it's a P3 anomaly
        final List<Duration> durations = new ArrayList<>();

        transactionWrapper.execute(status -> {
            // Clear previous observations on retries
            observations.clear();

            accountSelection.forEach(a -> {
                IntStream.rangeClosed(1, repeatedReads)
                        .forEach(value -> {
                            List<Account> accounts =
                                    accountRepository.findAccountTuplesById(a.getId().getId(), settings.getLockType());

                            observations.computeIfAbsent(a.getId().getId(), x -> new ArrayList<>())
                                    .add(accounts.size()); // Must match predicate
                        });
            });
            return null;
        }, durations::addAll);

        // Sum up for reporting
        observations.forEach((id, balances) -> {
            List<Integer> distinctValues = balances.stream().distinct().toList();
            if (distinctValues.size() != 1) {
                anomalies.computeIfAbsent(id, x -> new ConcurrentSkipListSet<>())
                        .addAll(distinctValues);
            }
        });

        return durations;
    }

    private List<Duration> createRows(TransactionWrapper transactionWrapper) {
        final List<Duration> durations = new ArrayList<>();

        transactionWrapper.execute(status -> {
            accountSelection.forEach(a -> {
                Account extra = new Account();
                extra.setId(new Account.Id(a.getId().getId(), RandomData.randomString(32)));
                extra.setBalance(BigDecimal.TEN);
                extra.setName("New Type");

                accountRepository.createAccount(extra);
            });
            return null;
        }, durations::addAll);

        return durations;
    }

    private List<Duration> deleteRows(TransactionWrapper transactionWrapper) {
        final List<Duration> durations = new ArrayList<>();

        // Delete only the rows added by inserts, so the checking and credit accounts stay intact
        Integer rows = transactionWrapper.execute(status -> accountSelection.stream()
                .mapToInt(a -> accountRepository.deleteAddedAccounts(a.getId().getId()))
                .sum(), durations::addAll);
        deletedRows.addAndGet(rows);

        return durations;
    }

    @Override
    public Verification verify() {
        List<String> details = new ArrayList<>();
        details.add("Total Selects: %d".formatted(selects.get()));
        details.add("Total Inserts: %d".formatted(inserts.get()));
        details.add("Total Deletes: %d (%d rows)".formatted(deletes.get(), deletedRows.get()));

        if (!anomalies.isEmpty()) {
            anomalies.forEach((id, balances) ->
                    details.add("Observed phantom values for key %s: %s".formatted(id, balances)));
            details.add("To avoid anomalies, try repeatable-read or higher isolation");
        } else {
            details.add("You are good! %s".formatted(AsciiArt.happy()));
            details.add("To observe anomalies, try read-committed without locking");
        }

        return Verification.withDetails(anomalies.size(), "%d accounts returned phantom reads"
                .formatted(anomalies.size()), details);
    }
}

