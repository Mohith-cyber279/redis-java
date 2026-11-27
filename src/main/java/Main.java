import java.io.IOException;
import java.net.ServerSocket;
import java.net.Socket;
import java.io.OutputStream;
import java.io.InputStream;

public class Main {
  public static void main(String[] args){
  
    System.out.println("Logs from your program will appear here!");

      //initialized to not throw exception if the socket is not created proerly
       ServerSocket serverSocket = null;
       Socket clientSocket = null;
       int port = 6379;
       try {
         serverSocket = new ServerSocket(port);
         // Since the tester restarts your program quite often, setting SO_REUSEADDR
         // ensures that we don't run into 'Address already in use' errors
         serverSocket.setReuseAddress(true);
         // Wait for connection from client.
          clientSocket = serverSocket.accept();

InputStream input = clientSocket.getInputStream();
byte[] buffer = new byte[1024];
OutputStream output = clientSocket.getOutputStream();

while (true) {
    int byteRead = input.read(buffer);

    if (byteRead == -1) {
        break;
    }

    output.write("+PONG\r\n".getBytes());
}
       } catch (IOException e) {
         System.out.println("IOException: " + e.getMessage());
       } finally {
         try {
           if (clientSocket != null) {
             clientSocket.close();
           }
         } catch (IOException e) {
           System.out.println("IOException: " + e.getMessage());
         }
       }
  }
}
