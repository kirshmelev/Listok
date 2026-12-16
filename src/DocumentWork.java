package io.alex.listok;

import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

/** Serializes PDF operations. Work from a closed document must not delay the next one. */
final class DocumentWork {
  static final class Scope {
    private volatile boolean retired;
  }

  private static final class Job implements Runnable {
    final Scope scope;
    final Runnable action;

    Job(Scope scope, Runnable action) {
      this.scope = scope;
      this.action = action;
    }

    public void run() {
      if (!scope.retired) action.run();
    }
  }

  private final ThreadPoolExecutor executor = new ThreadPoolExecutor(
      1, 1, 0, TimeUnit.MILLISECONDS, new LinkedBlockingQueue<>());

  synchronized void execute(Scope scope, Runnable action) {
    if (!scope.retired && !executor.isShutdown()) executor.execute(new Job(scope, action));
  }

  synchronized void retire(Scope scope, Runnable release) {
    if (scope.retired) return;
    scope.retired = true;
    executor.getQueue().removeIf(item -> item instanceof Job && ((Job) item).scope == scope);
    // Let an active renderer operation finish before closing it. Cleanup is not a cancellable job.
    executor.execute(release);
  }

  synchronized void shutdown() {
    executor.shutdown();
  }
}
