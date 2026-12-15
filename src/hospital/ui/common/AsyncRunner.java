package hospital.ui.common;

import hospital.service.BusinessException;

import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.SwingWorker;
import java.awt.Component;
import java.awt.Cursor;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * 统一 Swing 异步执行工具：
 * 1. 所有远端数据库读写都在后台线程执行，彻底消除界面卡死；
 * 2. 执行期间锁定提交按钮并展示等待状态，防止重复提交；
 * 3. 支持序号防乱序（SerialLoader），避免快速切换筛选条件时旧结果覆盖新结果。
 */
public final class AsyncRunner {

    private AsyncRunner() {
    }

    public static <T> void run(Component owner, JLabel statusLabel, String loadingText,
                               Supplier<T> task, Consumer<T> onSuccess,
                               JComponent... lockControls) {
        run(owner, statusLabel, loadingText, task, onSuccess, null, lockControls);
    }

    public static <T> void run(Component owner, JLabel statusLabel, String loadingText,
                               Supplier<T> task, Consumer<T> onSuccess, Runnable onAlways,
                               JComponent... lockControls) {
        String prevStatus = statusLabel == null ? null : statusLabel.getText();
        boolean[] prevEnabled = captureAndDisable(lockControls);
        if (owner != null) {
            owner.setCursor(Cursor.getPredefinedCursor(Cursor.WAIT_CURSOR));
        }
        if (statusLabel != null && loadingText != null) {
            statusLabel.setText(loadingText);
        }

        new SwingWorker<T, Void>() {
            @Override
            protected T doInBackground() {
                return task.get();
            }

            @Override
            protected void done() {
                restoreEnabled(lockControls, prevEnabled);
                if (owner != null) {
                    owner.setCursor(Cursor.getDefaultCursor());
                }
                try {
                    T result = get();
                    if (onSuccess != null) {
                        onSuccess.accept(result);
                    }
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    if (statusLabel != null && prevStatus != null) {
                        statusLabel.setText(prevStatus);
                    }
                } catch (ExecutionException e) {
                    Throwable cause = e.getCause();
                    if (statusLabel != null) {
                        statusLabel.setText("操作未完成：" + resolveMessage(cause));
                    }
                    UiUtil.showThrowable(owner, cause);
                } finally {
                    if (onAlways != null) {
                        onAlways.run();
                    }
                }
            }
        }.execute();
    }

    /**
     * 可中断防乱序加载器：适用于搜索、翻页、下拉联动，仅最新一次查询的结果会写回界面。
     */
    public static final class SerialLoader {
        private final AtomicLong sequence = new AtomicLong();

        /** 当前选择已清空时，让仍在途的旧结果失效。 */
        public void invalidate() {
            sequence.incrementAndGet();
        }

        public <T> void load(Component owner, Runnable onStart, Supplier<T> task,
                             Consumer<T> onSuccess, Consumer<Throwable> onError) {
            long token = sequence.incrementAndGet();
            if (onStart != null) {
                onStart.run();
            }
            if (owner != null) {
                owner.setCursor(Cursor.getPredefinedCursor(Cursor.WAIT_CURSOR));
            }
            new SwingWorker<T, Void>() {
                @Override
                protected T doInBackground() {
                    return task.get();
                }

                @Override
                protected void done() {
                    if (token != sequence.get()) {
                        return;
                    }
                    if (owner != null) {
                        owner.setCursor(Cursor.getDefaultCursor());
                    }
                    try {
                        T result = get();
                        if (onSuccess != null) {
                            onSuccess.accept(result);
                        }
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                    } catch (ExecutionException e) {
                        if (onError != null) {
                            onError.accept(e.getCause());
                        } else {
                            UiUtil.showThrowable(owner, e.getCause());
                        }
                    }
                }
            }.execute();
        }
    }

    public static String resolveMessage(Throwable error) {
        if (error == null) {
            return "操作失败，请稍后重试";
        }
        if (error instanceof BusinessException && error.getMessage() != null && !error.getMessage().isBlank()) {
            return error.getMessage();
        }
        Throwable cur = error;
        while (cur != null) {
            String msg = cur.getMessage();
            if (msg != null && !msg.isBlank()) {
                return msg;
            }
            cur = cur.getCause();
        }
        return "操作失败，请稍后重试";
    }

    private static boolean[] captureAndDisable(JComponent... controls) {
        if (controls == null || controls.length == 0) {
            return new boolean[0];
        }
        boolean[] states = new boolean[controls.length];
        for (int i = 0; i < controls.length; i++) {
            if (controls[i] != null) {
                states[i] = controls[i].isEnabled();
                controls[i].setEnabled(false);
            }
        }
        return states;
    }

    private static void restoreEnabled(JComponent[] controls, boolean[] states) {
        if (controls == null) {
            return;
        }
        for (int i = 0; i < controls.length; i++) {
            if (controls[i] != null) {
                controls[i].setEnabled(states[i]);
            }
        }
    }
}
