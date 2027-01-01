package id.rae.superdex;

interface IRaeService {
    void destroy() = 16777114;
    void exit() = 1;
    String execShell(String command) = 2;
    boolean setPhysicalDisplayPower(int mode) = 3;
    boolean setDisplayResolution(int width, int height, int density) = 4;
    boolean resetDisplayResolution() = 5;
    void injectTap(float x, float y) = 6;
    void injectKeyEvent(int keyCode) = 7;
    String getServiceInfo() = 8;
}
