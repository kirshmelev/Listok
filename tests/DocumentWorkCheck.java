package io.alex.listok;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

public final class DocumentWorkCheck {
  private static void await(CountDownLatch latch) {
    try {
      if (!latch.await(5, TimeUnit.SECONDS)) throw new AssertionError("Worker timed out");
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
      throw new AssertionError(e);
    }
  }

  public static void main(String[] args) {
    DocumentWork queue = new DocumentWork();
    CountDownLatch started = new CountDownLatch(1);
    CountDownLatch unblock = new CountDownLatch(1);
    CountDownLatch finished = new CountDownLatch(1);
    AtomicInteger stale = new AtomicInteger();
    List<Integer> order = new CopyOnWriteArrayList<>();
    DocumentWork.Scope first = new DocumentWork.Scope();
    try {
      queue.execute(first, () -> {
        order.add(0);
        started.countDown();
        await(unblock);
        // An in-flight task can try to enqueue more work as it shuts down.
        queue.execute(first, stale::incrementAndGet);
        order.add(1);
      });
      await(started);
      for (int i = 0; i < 10_000; i++) queue.execute(first, stale::incrementAndGet);
      queue.retire(first, () -> order.add(2));
      queue.retire(first, stale::incrementAndGet);
      queue.execute(first, stale::incrementAndGet);

      // Rapidly reopen the same underlying file, with a different lifecycle per open.
      for (int i = 0; i < 30; i++) {
        DocumentWork.Scope interrupted = new DocumentWork.Scope();
        queue.execute(interrupted, stale::incrementAndGet);
        queue.retire(interrupted, () -> order.add(3));
      }
      DocumentWork.Scope next = new DocumentWork.Scope();
      queue.execute(next, () -> {
        order.add(4);
        finished.countDown();
      });
      unblock.countDown();
      await(finished);
      if (stale.get() != 0 || order.size() != 34 || order.get(0) != 0 || order.get(1) != 1
          || order.get(2) != 2 || order.get(33) != 4) {
        throw new AssertionError("Stale jobs or incorrect close ordering: " + stale + ", " + order);
      }
    } finally {
      unblock.countDown();
      queue.shutdown();
    }
    System.out.println("DocumentWork: cancelled queued opens and renders; serial cleanup exactly once.");
  }
}
