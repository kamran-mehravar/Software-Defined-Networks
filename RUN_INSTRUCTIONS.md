# Run Instructions – Floodlight Custom Load Balancer

## 1. Prerequisites
the following dependencies are installed on your system:
- **Java 8** (Floodlight requires Java 8; newer versions may cause issues).
- **Apache Ant** for building Floodlight.
- **Open vSwitch (OVS)** with OpenFlow 1.3 support.
- **Mininet** for network emulation.

---

## 2. Build and Run Floodlight

### Stop any existing processes

sudo killall -9 java || true
sudo pkill -f floodlight || true


### Restart OVS service

sudo systemctl restart openvswitch-switch


### Clean and rebuild Floodlight

cd floodlight
sudo ant clean
sudo ant


### Run Floodlight with the custom load balancer module

sudo java -jar target/floodlight.jar | tee /tmp/floodlight_live.log


Floodlight runs on:
- **OpenFlow port:** `6653`
- **REST API port:** `8080`

---

## 3. Run Mininet Topology

The provided `mynet.py` file creates:
- **3 backend servers** (h1–h3)
- **2 clients** (c1, c2)
- **4 OpenFlow switches** (s1–s4)

Start Mininet with the custom topology:

sudo mn --custom mynet.py --topo mytopo \
  --controller=remote,ip=127.0.0.1,port=6653 \
  --switch=ovs,protocols=OpenFlow13


Verify connectivity:

mininet> pingall


---

## 4. Test REST API

### Add a Virtual Endpoint (VIP/VMAC)

curl -X POST http://localhost:8080/nlb/endpoints/json \
  -H "Content-Type: application/json" \
  -d '{"name":"web","address":"192.168.1.100","mac":"00:00:00:00:01:00"}'


### Add Backend Nodes

curl -X POST http://localhost:8080/nlb/nodes/json \
  -H "Content-Type: application/json" \
  -d '{"address":"192.168.1.20","macAddress":"00:00:00:00:02:14","portNumber":"4"}'

(Repeat for h2 and h3.)

### Change the Consecutive N value
`
curl -X POST http://localhost:8080/nlb/config/consecutive-n/json \
  -H "Content-Type: application/json" \
  -d '{"endpointName":"web","consecutiveN":5}'

### Enable Static Mapping

curl -X POST http://localhost:8080/nlb/mapping/static/json \
  -H "Content-Type: application/json" \
  -d '{"endpointName":"web","backendAddress":"192.168.1.21"}'


### Retrieve Statistics

curl -X GET http://localhost:8080/nlb/stats/json | python -m json.tool


---

## 5. Monitoring and Debugging

- Floodlight logs are saved in:
  ```
  /tmp/floodlight_live.log
  ```

- Check active flows in Open vSwitch:
  
  sudo ovs-ofctl -O OpenFlow13 dump-flows s1

---

## 6. Stop and Clean Up

### Stop Floodlight

sudo killall -9 java || true
sudo pkill -f floodlight || true


### Clean up Mininet

sudo mn -c

---

