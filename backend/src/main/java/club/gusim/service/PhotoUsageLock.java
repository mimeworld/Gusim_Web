package club.gusim.service;

import java.util.concurrent.locks.*;
import java.util.function.Supplier;
import org.springframework.stereotype.Component;

/**
 * Keeps "is this photo unused? then delete it" from interleaving with "does this photo exist? then
 * reference it". Callers hold it outside the DAO transaction, so the commit is covered as well. It
 * is process-local: running several API instances would need a database lock instead.
 */
@Component
public class PhotoUsageLock {
    private final ReadWriteLock lock = new ReentrantReadWriteLock(true);

    public <T> T runWhileReferencing(Supplier<T> action) {
        return run(lock.readLock(), action);
    }

    public <T> T runWhileRemoving(Supplier<T> action) {
        return run(lock.writeLock(), action);
    }

    private <T> T run(Lock held, Supplier<T> action) {
        held.lock();
        try {
            return action.get();
        } finally {
            held.unlock();
        }
    }
}
