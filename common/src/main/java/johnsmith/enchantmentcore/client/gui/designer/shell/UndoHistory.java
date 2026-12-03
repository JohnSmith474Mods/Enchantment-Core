package johnsmith.enchantmentcore.client.gui.designer.shell;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Objects;
import java.util.function.Function;

/**
 * Snapshot-based Undo/Redo history stack supporting continuous-edit coalescing (typing, slider drags,
 * and 3D gizmo drags) and selected-node path restoration.
 *
 * @param <T> The mutable or immutable draft state type being versioned.
 */
public final class UndoHistory<T> {

    public record Entry<T>(T snapshot, String selectedPath, String actionLabel, String coalesceKey, long timestampMs) {}

    private static final int MAX_ENTRIES = 64;
    private static final long COALESCE_WINDOW_MS = 650L;

    private final Function<T, T> copier;
    private final Deque<Entry<T>> undoStack = new ArrayDeque<>();
    private final Deque<Entry<T>> redoStack = new ArrayDeque<>();
    private Entry<T> current;

    public UndoHistory(Function<T, T> copier, T initialState, String initialPath) {
        this.copier = Objects.requireNonNull(copier);
        this.reset(initialState, initialPath);
    }

    /**
     * Resets the history with a new baseline state (e.g., when switching target enchantments).
     */
    public void reset(T state, String selectedPath) {
        this.undoStack.clear();
        this.redoStack.clear();
        this.current = new Entry<>(this.copier.apply(state), selectedPath, "Initial State", null, System.currentTimeMillis());
    }

    /**
     * Records a discrete, immediately undoable snapshot (e.g., button click, dropdown change, add/delete).
     */
    public void push(T newState, String selectedPath, String actionLabel) {
        pushInternal(newState, selectedPath, actionLabel, null);
    }

    /**
     * Records a live/continuous edit snapshot, coalescing rapid updates sharing {@code coalesceKey}
     * within {@value #COALESCE_WINDOW_MS}ms into a single undoable step.
     */
    public void pushCoalesced(T newState, String selectedPath, String actionLabel, String coalesceKey) {
        pushInternal(newState, selectedPath, actionLabel, coalesceKey);
    }

    private void pushInternal(T newState, String selectedPath, String actionLabel, String coalesceKey) {
        long now = System.currentTimeMillis();
        T copy = this.copier.apply(newState);
        String label = (actionLabel == null || actionLabel.isBlank()) ? "Edit" : actionLabel;

        boolean canCoalesce = coalesceKey != null
                && !coalesceKey.isEmpty()
                && this.current != null
                && Objects.equals(this.current.coalesceKey(), coalesceKey)
                && (now - this.current.timestampMs()) <= COALESCE_WINDOW_MS
                && !this.undoStack.isEmpty();

        if (canCoalesce) {
            // Update current snapshot in place without pushing an extra undo entry
            this.current = new Entry<>(copy, selectedPath, label, coalesceKey, now);
            this.redoStack.clear();
            return;
        }

        if (this.current != null) {
            this.undoStack.push(this.current);
            while (this.undoStack.size() > MAX_ENTRIES) {
                this.undoStack.removeLast();
            }
        }
        this.current = new Entry<>(copy, selectedPath, label, coalesceKey, now);
        this.redoStack.clear();
    }

    /**
     * Updates the stored selected path of the current entry without creating a new undo step.
     */
    public void updateCurrentPath(String selectedPath) {
        if (this.current != null) {
            this.current = new Entry<>(this.current.snapshot(), selectedPath, this.current.actionLabel(), this.current.coalesceKey(), this.current.timestampMs());
        }
    }

    public boolean canUndo() {
        return !this.undoStack.isEmpty();
    }

    public boolean canRedo() {
        return !this.redoStack.isEmpty();
    }

    /**
     * Human-readable description of the next action that will be undone (e.g., {@code "Change Weight"}).
     */
    public String peekUndoLabel() {
        return this.current != null && canUndo() ? this.current.actionLabel() : "";
    }

    /**
     * Human-readable description of the next action that will be redone.
     */
    public String peekRedoLabel() {
        return !this.redoStack.isEmpty() ? this.redoStack.peek().actionLabel() : "";
    }

    /**
     * Steps back one snapshot and returns a fresh defensive copy of the restored entry, or {@code null} if unavailable.
     */
    public Entry<T> undo() {
        if (this.undoStack.isEmpty()) return null;
        if (this.current != null) {
            this.redoStack.push(this.current);
        }
        this.current = this.undoStack.pop();
        return new Entry<>(this.copier.apply(this.current.snapshot()), this.current.selectedPath(),
                this.current.actionLabel(), null, this.current.timestampMs());
    }

    /**
     * Steps forward one snapshot and returns a fresh defensive copy of the restored entry, or {@code null} if unavailable.
     */
    public Entry<T> redo() {
        if (this.redoStack.isEmpty()) return null;
        if (this.current != null) {
            this.undoStack.push(this.current);
        }
        this.current = this.redoStack.pop();
        return new Entry<>(this.copier.apply(this.current.snapshot()), this.current.selectedPath(),
                this.current.actionLabel(), null, this.current.timestampMs());
    }
}
