package net.kdt.pojavlaunch.fragments

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.unit.dp
import kotlin.math.*
import kotlin.random.Random

@Composable internal fun Gem() {
    Canvas(Modifier.size(34.dp)){
        fun face(hex:Long,vararg points:Int){
            val path=Path()
            for(i in points.indices step 2){
                val x=points[i]*size.width/32
                val y=points[i+1]*size.height/32
                if(i==0)path.moveTo(x,y) else path.lineTo(x,y)
            }
            path.close()
            drawPath(path,Color(hex))
        }
        face(0xff714cdb,2,12,16,1,30,12,27,24,16,31,5,24)
        face(0xffbda4ff,2,12,16,1,11,14)
        face(0xff9776f2,11,14,16,1,22,14)
        face(0xff5934ab,22,14,30,12,27,24,16,31)
        face(0xff8961f1,11,14,22,14,16,31)
        face(0xffe6dcff,16,1,18,9,16,12,14,9)
    }
}

// Draw in integer pixel steps so the horizon can extend to any aspect ratio.
@Composable internal fun Landscape() {
    Canvas(Modifier.fillMaxSize()) {
        val w=size.width
        val h=size.height
        val u=min(w/110f,h/90f).coerceAtLeast(1f)
        val cols=ceil(w/u).toInt()
        val rows=ceil(h/u).toInt()
        val rng=Random(42)
        fun rect(x:Int,y:Int,width:Int,height:Int,c:Long){
            drawRect(Color(c), Offset(floor(x*u),floor(y*u)), Size(ceil(width*u)+1,ceil(height*u)+1))
        }
        drawRect(Brush.verticalGradient(0f to Color(0xff393072),.36f to Color(0xff9677da),
            .61f to Color(0xffffb9b6),.72f to Color(0xffffd5ac),1f to Color(0xff6755a6)))
        repeat(cols*rows/240){
            val x=rng.nextInt(cols)
            val y=rng.nextInt(rows/2)
            rect(x,y,1,1,0x99ffffff)
            if(it%13==0){rect(x-1,y,3,1,0x99ffffff);rect(x,y-1,1,3,0x99ffffff)}
        }
        val sunX=cols*76/100
        val sunY=rows*44/100
        val radius=min(14,rows/8)
        drawCircle(Brush.radialGradient(listOf(Color(0xffffd7ac),Color.Transparent),Offset(sunX*u,sunY*u),radius*u*2.4f),
            radius*u*2.4f,Offset(sunX*u,sunY*u))
        for(i in -radius..radius){
            val n=sqrt((radius*radius-i*i).toFloat()).roundToInt()
            rect(sunX-n,sunY+i,n*2+1,1,0xffffedcb)
        }
        repeat(cols/13){
            val x=rng.nextInt(cols)
            val y=rng.nextInt(rows/3,rows*57/100)
            rect(x,y,16,1,0x70ffe2ec);rect(x+4,y-2,7,2,0x54ffe2ec)
        }
        val shore=rows*76/100
        for(i in 0..2){
            val c=listOf(0xffad81bb,0xff7965ac,0xff524887)[i]
            for(x in 0..cols step 2){
                val rise=abs(sin(x*.036+i*1.46))*.14+abs(sin(x*.122+i))*.034
                val y=(rows*(.64+i*.066-rise)).toInt()
                rect(x,y,2,shore-y+1,c)
            }
        }
        drawRect(Brush.verticalGradient(listOf(Color(0xffdda2d0),Color(0xff7961b7)),shore*u,h),Offset(0f,shore*u),Size(w,h-shore*u))
        repeat(cols){
            val x=rng.nextInt(cols);val y=rng.nextInt(shore,rows)
            rect(x,y,rng.nextInt(2,10),1,if(abs(x-sunX)<12)0x99ffd6c4 else 0x446450a5)
        }
        fun pine(x:Int,y:Int,n:Int,c:Long){
            rect(x-1,y-n,2,n,c)
            for(k in 1..4){
                val a=k*n/16
                rect(x-a,y-n+k*n/7,a*2+1,n/7,c)
            }
        }
        for(x in 0..cols step 2){
            val y=shore+(rows*.18*sin(x*2.9/cols)).toInt()
            rect(x,y,2,rows-y+1,0xff392f69)
            if(x%6==0)pine(x,y,rng.nextInt(7,17),0xff392f69)
        }
        val ground=rows*81/100
        val hut=cols*30/100
        for(x in 0..cols/2 step 3){
            val y=ground+max(0,x-hut-8)/2
            rect(x,y,3,rows-y+1,0xff211d48);rect(x,y,3,2,0xff64488a)
            if(x<hut-11 && x%9==0)pine(x,y,rng.nextInt(16,30),0xff292352)
        }
        rect(hut-8,ground-10,17,10,0xff48325a)
        rect(hut+4,ground-18,3,10,0xff39244d)
        for(i in 0..8)rect(hut-i-1,ground-18+i,2*i+3,2,0xff292146)
        for(x in listOf(hut-6,hut+3))rect(x,ground-7,3,4,0xffffc26f)
        rect(hut-1,ground-6,2,6,0xff211b42)
        pine(cols-4,rows,rows/3,0xff211d48)
        drawRect(Brush.horizontalGradient(listOf(Color(0x3d201443),Color.Transparent)))
    }
}

