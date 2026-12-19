package io.xixi.go447;
import java.util.*;
/** The desktop has no implementation of this interface and never calls a provider. */
interface PhonePort {
    Map<String,Object> snapshot();
    Map<String,Object> receive(Map<String,Object> request)throws Exception;
    void cancel(boolean revoke)throws Exception;
}
