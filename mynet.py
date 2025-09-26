from mininet.topo import Topo

class MyTopo(Topo):
    def __init__(self):
        # Initialize topology
        Topo.__init__(self)
        
        # Add hosts (servers) - 3 servers as requested
        h1 = self.addHost('h1', ip='192.168.1.20/24', mac='00:00:00:00:02:14')
        h2 = self.addHost('h2', ip='192.168.1.21/24', mac='00:00:00:00:02:15')
        h3 = self.addHost('h3', ip='192.168.1.22/24', mac='00:00:00:00:02:16')
       
        # Add clients
        c1 = self.addHost('c1', ip='192.168.1.10/24', mac='10:00:00:00:12:23')
        c2 = self.addHost('c2', ip='192.168.1.11/24', mac='10:00:00:00:11:14')
        
        # Add 4 switches following Figure 1 structure
        s1 = self.addSwitch('s1', protocols='OpenFlow13')  # Central/core switch
        s2 = self.addSwitch('s2', protocols='OpenFlow13')  # Left switch for servers
        s3 = self.addSwitch('s3', protocols='OpenFlow13')  # Middle switch for servers
        s4 = self.addSwitch('s4', protocols='OpenFlow13')  # Right switch for servers
        
        # Connect clients to central switch s1
        self.addLink(c1, s1, port2=1)  # c1 -> s1 port 1
        self.addLink(c2, s1, port2=2)  # c2 -> s1 port 2
        
        # Connect servers to their respective switches
        self.addLink(h1, s2, port2=4)  # h1 -> s2 port 4
        self.addLink(h2, s3, port2=5)  # h2 -> s3 port 5
        self.addLink(h3, s4, port2=6)  # h3 -> s4 port 6
        
        # Inter-switch connections (central switch connects to all server switches)
        self.addLink(s1, s2, port1=3, port2=1)  # s1 port 3 <-> s2 port 1
        self.addLink(s1, s3, port1=4, port2=1)  # s1 port 4 <-> s3 port 1
        self.addLink(s1, s4, port1=5, port2=1)  # s1 port 5 <-> s4 port 1

topos = {'mytopo': (lambda: MyTopo())}
