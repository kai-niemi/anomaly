package se.cloudneutral.anomaly.workload;

import java.lang.reflect.InvocationTargetException;

import org.springframework.util.Assert;

import se.cloudneutral.anomaly.model.Settings;
import se.cloudneutral.anomaly.repository.AccountRepository;

public final class WorkloadBuilder<T extends AnomalyWorkload> {
    public static <T extends AbstractAnomalyWorkload> WorkloadBuilder<T> builder(Class<T> clazz) {
        return new WorkloadBuilder<>(clazz);
    }

    private final Class<T> clazz;

    private AccountRepository accountRepository;

    private Settings settings;

    private WorkloadBuilder(Class<T> clazz) {
        this.clazz = clazz;
    }

    public WorkloadBuilder<T> withAccountRepository(AccountRepository accountRepository) {
        this.accountRepository = accountRepository;
        return this;
    }

    public WorkloadBuilder<T> withSettings(Settings settings) {
        this.settings = settings;
        return this;
    }

    public T build() {
        try {
            Assert.notNull(accountRepository, "accountRepository is null");
            Assert.notNull(settings, "settings is null");
            return clazz.getDeclaredConstructor(AccountRepository.class, Settings.class)
                    .newInstance(accountRepository, settings);
        } catch (InvocationTargetException e) {
            // Surface exceptions thrown by the workload constructor (such as rejected settings) as is
            if (e.getCause() instanceof RuntimeException re) {
                throw re;
            }
            throw new RuntimeException(e.getCause());
        } catch (InstantiationException | IllegalAccessException | NoSuchMethodException e) {
            throw new RuntimeException(e);
        }
    }
}
