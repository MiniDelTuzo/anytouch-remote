package main

import (
	"bufio"
	"context"
	"crypto/rand"
	"flag"
	"fmt"
	"math/big"
	"net"
	"net/http"
	"os"
	"os/exec"
	"runtime"
	"time"
)

func randomPIN() string {
	n, err := rand.Int(rand.Reader, big.NewInt(1000000))
	if err != nil {
		return "123456"
	}
	return fmt.Sprintf("%06d", n.Int64())
}

func openBrowser(url string) {
	var cmd *exec.Cmd
	switch runtime.GOOS {
	case "windows":
		cmd = exec.Command("rundll32", "url.dll,FileProtocolHandler", url)
	case "darwin":
		cmd = exec.Command("open", url)
	default:
		cmd = exec.Command("xdg-open", url)
	}
	_ = cmd.Start()
}

func main() {
	port := flag.Int("port", 8766, "puerto del panel")
	noBrowser := flag.Bool("no-browser", false, "no abrir la página de control")
	pinFlag := flag.String("pin", "", "PIN fijo (solo para pruebas)")
	flag.Parse()

	pin := *pinFlag
	if pin == "" {
		pin = randomPIN()
	}
	controller := NewController(newPlatformBackend())
	server := NewServer(pin, *port, controller)

	ln, err := net.Listen("tcp", fmt.Sprintf(":%d", *port))
	if err != nil {
		fmt.Println("AnyTouch Remote no pudo arrancar: el puerto", *port, "está ocupado.")
		fmt.Println("Seguramente ya tienes AnyTouch Remote abierto. Te abro su página de control.")
		if !*noBrowser {
			openBrowser(fmt.Sprintf("http://127.0.0.1:%d/control", *port))
			fmt.Println("Pulsa Enter para cerrar esta ventana.")
			bufio.NewReader(os.Stdin).ReadString('\n')
		}
		os.Exit(1)
	}

	httpServer := &http.Server{Handler: server.Handler()}
	go func() {
		_ = httpServer.Serve(ln)
	}()

	ips := lanIPs()
	fmt.Println("==============================================")
	fmt.Println("  AnyTouch Remote en marcha")
	fmt.Println("==============================================")
	if len(ips) > 0 {
		fmt.Println("  En el iPhone abre (o escanea el QR):")
		fmt.Printf("    http://%s:%d\n", ips[0], *port)
	} else {
		fmt.Println("  No detecto red local: conecta el PC a la Wi-Fi.")
	}
	fmt.Println("  PIN:", pin)
	fmt.Println()
	fmt.Println("  Para parar: pulsa «Salir» en la página de")
	fmt.Println("  control o cierra esta ventana. No queda")
	fmt.Println("  nada en segundo plano.")
	fmt.Println("==============================================")

	if !*noBrowser {
		openBrowser(fmt.Sprintf("http://127.0.0.1:%d/control", *port))
	}

	<-server.quit
	controller.ReleaseDrag()
	ctx, cancel := context.WithTimeout(context.Background(), 2*time.Second)
	defer cancel()
	_ = httpServer.Shutdown(ctx)
	fmt.Println("AnyTouch Remote parado. Ya puedes cerrar esta ventana.")
}
