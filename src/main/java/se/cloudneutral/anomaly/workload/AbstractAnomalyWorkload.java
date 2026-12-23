package se.cloudneutral.anomaly.workload;

import se.cloudneutral.anomaly.model.Settings;
import se.cloudneutral.anomaly.repository.AccountRepository;

public abstract class AbstractAnomalyWorkload implements AnomalyWorkload {
    protected final AccountRepository accountRepository;

    protected final Settings settings;

    public AbstractAnomalyWorkload(AccountRepository accountRepository, Settings settings) {
        this.accountRepository = accountRepository;
        this.settings = settings;
    }
}
