package com.parentalcontrol.child

import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress

/** IPv4/UDP DNS packet helper. TCP DNS, IPv6 and encrypted DNS bypasses require separate handling. */
object DnsPacketParser {
    private const val UDP = 17
    private data class Packet(val ipLen:Int, val udpStart:Int, val dnsStart:Int, val dnsLen:Int, val src:Int, val dst:Int, val srcPort:Int, val dstPort:Int)

    private fun parse(b:ByteArray, length:Int):Packet? {
        if(length<28 || (b[0].toInt() ushr 4 and 15)!=4) return null
        val ipLen=(b[0].toInt() and 15)*4
        if(ipLen<20 || length<ipLen+8 || (b[9].toInt() and 255)!=UDP) return null
        val udp=ipLen; val srcPort=u16(b,udp); val dstPort=u16(b,udp+2); val udpLen=u16(b,udp+4)
        if(dstPort!=53 || udpLen<20 || udp+udpLen>length) return null
        return Packet(ipLen,udp,udp+8,udpLen-8,read32(b,12),read32(b,16),srcPort,dstPort)
    }
    fun extractQueriedDomain(packet: java.nio.ByteBuffer):String? {
        return try {
            val b=ByteArray(packet.remaining()); packet.get(b); val p=parse(b,b.size) ?: return null
            if(p.dnsLen<17) return null
            var pos=p.dnsStart+12; val end=p.dnsStart+p.dnsLen; val labels=mutableListOf<String>()
            while(pos<end) { val n=b[pos++].toInt() and 255; if(n==0) break; if(n>63 || pos+n>end) return null; labels.add(String(b,pos,n,Charsets.US_ASCII)); pos+=n }
            if(labels.isEmpty()) null else labels.joinToString(".").lowercase().trimEnd('.')
        } catch(_:Exception){null}
    }

    fun buildNxDomainResponse(original:ByteArray,length:Int):ByteArray {
        val p=parse(original,length) ?: return ByteArray(0)
        val dns=original.copyOfRange(p.dnsStart,p.dnsStart+p.dnsLen)
        if(dns.size<12) return ByteArray(0)
        val flags=u16(dns,2); put16(dns,2,(flags or 0x8000 or 0x0080) and 0xfff0 or 3)
        put16(dns,6,0); put16(dns,8,0); put16(dns,10,0)
        return wrapResponse(original,p,dns)
    }

    fun forwardToRealResolver(original:ByteArray,length:Int,protectSocket:(DatagramSocket)->Boolean):ByteArray {
        val p=parse(original,length) ?: return ByteArray(0)
        val query=original.copyOfRange(p.dnsStart,p.dnsStart+p.dnsLen)
        val socket=DatagramSocket()
        try {
            if(!protectSocket(socket)) return ByteArray(0)
            socket.soTimeout=2500
            val server=InetAddress.getByName("1.1.1.1")
            socket.send(DatagramPacket(query,query.size,server,53))
            val buf=ByteArray(4096); val reply=DatagramPacket(buf,buf.size); socket.receive(reply)
            return wrapResponse(original,p,buf.copyOf(reply.length))
        } catch(_:Exception){ return ByteArray(0) } finally { socket.close() }
    }

    private fun wrapResponse(original:ByteArray,p:Packet,dns:ByteArray):ByteArray {
        val udpLen=8+dns.size; val total=p.ipLen+udpLen; val out=ByteArray(total)
        System.arraycopy(original,0,out,0,p.ipLen)
        // swap IPv4 addresses
        System.arraycopy(original,16,out,12,4); System.arraycopy(original,12,out,16,4)
        out[2]=(total ushr 8).toByte(); out[3]=total.toByte(); out[6]=0; out[7]=0; out[10]=0; out[11]=0
        out[8]=(original[8].toInt().coerceAtLeast(1)-1).toByte()
        out[9]=UDP.toByte()
        val u=p.ipLen
        put16(out,u,p.dstPort); put16(out,u+2,p.srcPort); put16(out,u+4,udpLen); put16(out,u+6,0)
        System.arraycopy(dns,0,out,u+8,dns.size)
        put16(out,10,checksum(out,0,p.ipLen))
        // UDP checksum is optional for IPv4; zero is valid.
        return out
    }
    private fun u16(b:ByteArray,i:Int)=((b[i].toInt() and 255) shl 8) or (b[i+1].toInt() and 255)
    private fun put16(b:ByteArray,i:Int,v:Int){b[i]=(v ushr 8).toByte();b[i+1]=v.toByte()}
    private fun read32(b:ByteArray,i:Int)=((b[i].toInt() and 255) shl 24) or ((b[i+1].toInt() and 255) shl 16) or ((b[i+2].toInt() and 255) shl 8) or (b[i+3].toInt() and 255)
    private fun checksum(b:ByteArray,start:Int,len:Int):Int { var sum=0L; var i=start; while(i+1<start+len){sum+=(((b[i].toInt() and 255) shl 8) or (b[i+1].toInt() and 255)).toLong();i+=2}; if(i<start+len)sum+=((b[i].toInt() and 255) shl 8).toLong(); while((sum ushr 16)!=0L)sum=(sum and 0xffff)+(sum ushr 16); return sum.inv().toInt() and 0xffff }
}
