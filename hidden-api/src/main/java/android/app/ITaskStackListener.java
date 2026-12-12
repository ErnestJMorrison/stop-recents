package android.app;

import android.os.Binder;
import android.os.IBinder;
import android.os.IInterface;

/**
 * The framework's task stack listener. Its callbacks changed many times across releases, so no
 * method is declared here: implementations override onTransact and treat every call as "the task
 * list may have changed", which never depends on the device's callback order.
 */
public interface ITaskStackListener extends IInterface {
    abstract class Stub extends Binder implements ITaskStackListener {
        @Override
        public IBinder asBinder() {
            throw new RuntimeException("Stub!");
        }
    }
}
