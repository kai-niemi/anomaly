package se.cloudneutral.anomaly.workload;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.atomic.AtomicInteger;

import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.data.util.Pair;

import se.cloudneutral.anomaly.model.Account;
import se.cloudneutral.anomaly.model.AccountType;
import se.cloudneutral.anomaly.model.LockType;
import se.cloudneutral.anomaly.model.Settings;
import se.cloudneutral.anomaly.repository.AccountRepository;
import se.cloudneutral.anomaly.transaction.TransactionWrapper;
import se.cloudneutral.anomaly.util.AnsiConsole;
import se.cloudneutral.anomaly.util.AsciiArt;
import static se.cloudneutral.anomaly.util.RandomData.selectRandom;

/**
 * Each iteration is either a writer or a reader transaction on a random account tuple:
 * <ul>
 *     <li>Writers transfer an amount between the credit and checking account of the tuple,
 *     so the committed sum of every tuple stays constant.</li>
 *     <li>Readers read the two accounts in separate statements. Seeing a sum other than the
 *     constant means the reader observed a mix of two committed states (read skew).</li>
 * </ul>
 */
@WorkloadTitle("A5A read skew anomaly")
public class ReadSkew extends AbstractAnomalyWorkload {
    private static final BigDecimal TUPLE_SUM = new BigDecimal("1000.00");

    private List<Account> accountSelection;

    private final List<Pair<Long, BigDecimal>> discrepancies = Collections.synchronizedList(new ArrayList<>());

    private final AtomicInteger reads = new AtomicInteger();

    private final AtomicInteger writes = new AtomicInteger();

    public ReadSkew(AccountRepository accountRepository, Settings settings) {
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
        final ThreadLocalRandom random = ThreadLocalRandom.current();
        final List<Duration> durations = new ArrayList<>();
        final Long id = selectRandom(accountSelection).getId().getId();

        if (random.nextBoolean()) {
            BigDecimal observedSum = transactionWrapper.execute(status -> readTupleSum(id), durations::addAll);
            reads.incrementAndGet();
            // Only the committed attempt counts: an optimistic reader that detected a concurrent
            // change has been rolled back and retried
            if (observedSum.compareTo(TUPLE_SUM) != 0) {
                discrepancies.add(Pair.of(id, observedSum));
            }
        } else {
            final BigDecimal amount = BigDecimal.valueOf(random.nextDouble(10, 150))
                    .setScale(2, RoundingMode.HALF_UP);
            transactionWrapper.execute(status -> {
                // Transfer within the tuple, both writes bump the account version
                accountRepository.addBalance(id, AccountType.credit, amount.negate());
                accountRepository.addBalance(id, AccountType.checking, amount);
                return null;
            }, durations::addAll);
            writes.incrementAndGet();
        }

        return durations;
    }

    private BigDecimal readTupleSum(Long id) {
        final Account.Id creditId = new Account.Id(id, AccountType.credit);
        final Account.Id checkingId = new Account.Id(id, AccountType.checking);

        // Read each account separately (rather than using an aggregate)
        Account credit = accountRepository.findAccountById(creditId, settings.getLockType());
        Account checking = accountRepository.findAccountById(checkingId, settings.getLockType());

        if (settings.isOptimisticLocking()) {
            // Validate the read: writers bump the version of both accounts in the same commit,
            // so an unchanged version of the first account means both reads saw the same state
            Account recheck = accountRepository.findAccountById(creditId, LockType.none);
            if (!Objects.equals(recheck.getVersion(), credit.getVersion())) {
                throw new OptimisticLockingFailureException("Account %s changed during read (version %d -> %d)"
                        .formatted(creditId, credit.getVersion(), recheck.getVersion()));
            }
        }

        return credit.getBalance().add(checking.getBalance());
    }

    @Override
    public Verification verify(AnsiConsole console) {
        console.green("Reads: %d".formatted(reads.get()));
        console.green("Writes: %d".formatted(writes.get()));

        if (discrepancies.isEmpty()) {
            console.green("No account balance discrepancies %s".formatted(AsciiArt.happy()));
            console.green("To observe anomalies, try read-committed without locking and "
                          + "narrowed account selection");
            return Verification.consistent("No inconsistent tuple sums in %d reads".formatted(reads.get()));
        } else {
            discrepancies
                    .stream()
                    .limit(10)
                    .forEach(tuple -> console.red(
                            "Observed inconsistent sum for account tuple id: %s (%,.2f) - expected %,.2f"
                                    .formatted(tuple.getFirst(), tuple.getSecond(), TUPLE_SUM)));
            console.red("Total of %d account balance discrepancies (listing top 10): %s"
                    .formatted(discrepancies.size(), AsciiArt.flipTableRoughly()));
            return new Verification(discrepancies.size(), "%d reads saw an inconsistent tuple sum"
                    .formatted(discrepancies.size()));
        }
    }
}
