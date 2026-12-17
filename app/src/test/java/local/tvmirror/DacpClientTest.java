package local.tvmirror;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class DacpClientTest {
    @Test
    public void namesTheSendersService() {
        assertEquals("iTunes_Ctrl_A1B2C3D4E5F60718", DacpClient.serviceName("A1B2C3D4E5F60718"));
    }

    @Test
    public void buildsTheRequestAppleRemotesSend() {
        assertEquals("GET /ctrl-int/1/playpause HTTP/1.1\r\n"
                        + "Host: 192.168.1.50:3689\r\n"
                        + "Active-Remote: 1234567890\r\n"
                        + "Connection: close\r\n\r\n",
                DacpClient.request(DacpClient.PLAY_PAUSE, "192.168.1.50", 3689, "1234567890"));
    }

    @Test
    public void usesAppleCommandNames() {
        assertEquals("playpause", DacpClient.PLAY_PAUSE);
        assertEquals("nextitem", DacpClient.NEXT);
        assertEquals("previtem", DacpClient.PREVIOUS);
    }
}
