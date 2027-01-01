package id.rae.superdex;

interface IRaeService {
    void destroy() = 16777114;
    String exec(String cmd) = 1;
    boolean setInternalDisplaysOff(boolean off) = 2;
    String getDisplayReport() = 3;
}
