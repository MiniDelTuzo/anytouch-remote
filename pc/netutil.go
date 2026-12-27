package main

import (
	"net"
	"sort"
	"strings"
)

// lanIPs devuelve las IPv4 locales ordenadas de más a menos probable de
// ser la de la Wi-Fi/LAN real: primero la ruta por defecto, luego
// 192.168.x / 10.x / 172.16-31.x, penalizando interfaces virtuales/VPN.
func lanIPs() []string {
	preferred := ""
	if conn, err := net.Dial("udp", "8.8.8.8:80"); err == nil {
		if addr, ok := conn.LocalAddr().(*net.UDPAddr); ok && addr.IP != nil {
			preferred = addr.IP.String()
		}
		conn.Close()
	}

	type cand struct {
		ip    string
		score int
	}
	var cands []cand
	ifaces, _ := net.Interfaces()
	for _, ifc := range ifaces {
		if ifc.Flags&net.FlagUp == 0 || ifc.Flags&net.FlagLoopback != 0 {
			continue
		}
		addrs, _ := ifc.Addrs()
		for _, a := range addrs {
			var ip net.IP
			switch v := a.(type) {
			case *net.IPNet:
				ip = v.IP
			case *net.IPAddr:
				ip = v.IP
			}
			ip4 := ip.To4()
			if ip4 == nil || ip4.IsLoopback() || ip4.IsLinkLocalUnicast() {
				continue
			}
			score := 0
			s := ip4.String()
			switch {
			case strings.HasPrefix(s, "192.168."):
				score += 40
			case strings.HasPrefix(s, "10."):
				score += 30
			case is172Private(ip4):
				score += 20
			default:
				score += 5
			}
			name := strings.ToLower(ifc.Name)
			for _, bad := range []string{"vmware", "virtualbox", "hyper-v", "vethernet",
				"docker", "wsl", "tailscale", "vpn", "tap", "tun", "virtual", "loopback", "hamachi", "zerotier"} {
				if strings.Contains(name, bad) {
					score -= 60
				}
			}
			for _, good := range []string{"wi-fi", "wifi", "wlan", "ethernet", "en0", "eth0"} {
				if strings.Contains(name, good) {
					score += 15
				}
			}
			if s == preferred {
				score += 50
			}
			cands = append(cands, cand{s, score})
		}
	}
	sort.SliceStable(cands, func(i, j int) bool { return cands[i].score > cands[j].score })
	seen := map[string]bool{}
	var out []string
	for _, c := range cands {
		if !seen[c.ip] {
			seen[c.ip] = true
			out = append(out, c.ip)
		}
	}
	return out
}

func is172Private(ip net.IP) bool {
	return len(ip) == 4 && ip[0] == 172 && ip[1] >= 16 && ip[1] <= 31
}
