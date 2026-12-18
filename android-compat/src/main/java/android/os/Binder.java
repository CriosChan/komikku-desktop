package android.os;

import java.io.FileDescriptor;
import java.io.PrintWriter;

/**
 * Desktop Binder: everything lives in one process, so a transaction is a direct call to {@link #onTransact}
 * and the caller is always this app.
 */
public class Binder implements IBinder {
    private IInterface owner;
    private String descriptor;

    public Binder() {
    }

    public Binder(String descriptor) {
        this.descriptor = descriptor;
    }

    public static final int getCallingPid() {
        return Process.myPid();
    }

    public static final int getCallingUid() {
        return Process.myUid();
    }

    public static final int getCallingUidOrThrow() {
        return Process.myUid();
    }

    public static final UserHandle getCallingUserHandle() {
        return Process.myUserHandle();
    }

    public static final long clearCallingIdentity() {
        return 0;
    }

    public static final void restoreCallingIdentity(long token) {
    }

    public static final long setCallingWorkSourceUid(int workSource) {
        return 0;
    }

    public static final int getCallingWorkSourceUid() {
        return -1;
    }

    public static final long clearCallingWorkSource() {
        return 0;
    }

    public static final void restoreCallingWorkSource(long token) {
    }

    public static final void flushPendingCommands() {
    }

    public static final void joinThreadPool() {
    }

    public void attachInterface(IInterface owner, String descriptor) {
        this.owner = owner;
        this.descriptor = descriptor;
    }

    public String getInterfaceDescriptor() {
        return descriptor;
    }

    public boolean pingBinder() {
        return true;
    }

    public boolean isBinderAlive() {
        return true;
    }

    public IInterface queryLocalInterface(String descriptor) {
        return descriptor != null && descriptor.equals(this.descriptor) ? owner : null;
    }

    protected boolean onTransact(int code, Parcel data, Parcel reply, int flags) throws RemoteException {
        return false;
    }

    public void dump(FileDescriptor fd, String[] args) {
    }

    public void dumpAsync(FileDescriptor fd, String[] args) {
    }

    protected void dump(FileDescriptor fd, PrintWriter fout, String[] args) {
    }

    public final boolean transact(int code, Parcel data, Parcel reply, int flags) throws RemoteException {
        return onTransact(code, data, reply, flags);
    }

    public void linkToDeath(DeathRecipient recipient, int flags) {
    }

    public boolean unlinkToDeath(DeathRecipient recipient, int flags) {
        return true;
    }
}
