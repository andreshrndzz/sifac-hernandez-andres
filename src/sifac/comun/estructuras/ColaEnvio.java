package sifac.comun.estructuras;

import sifac.comun.entidades.Documento;

/*
 * RESPUESTA OBLIGATORIA DEL EXPERIMENTO (Seccion 2.3)
 * 2. Que devolvio al desencolar? FC-100. Que devuelve estaVacia()? true.
 * 4. verFrente(): FC-200.
 * 5. tamaño(): 1.
 * 
 * Explicacion de que paso con FC-200: Al desencolar el primer documento, 
 * la cola quedo vacia (frente = null), pero la referencia 'fin' quedo 
 * apuntando al nodo retirado en un estado inconsistente. Como nuestro metodo 
 * encolar pregunta si 'frente == null', la estructura logro corregirse sola y 
 * enlazo el FC-200 correctamente como nuevo frente. Sin embargo, si hubiese 
 * preguntado por el 'fin', el FC-200 se habria enganchado al nodo "fantasma", 
 * desconectandose de la cadena principal y perdiendose en la memoria sin 
 * generar errores visibles.
 */
public class ColaEnvio {

    private NodoDoc frente;
    private NodoDoc fin;
    private int cantidad;
    private boolean cerrada;
    private int totalEncolados;

    public ColaEnvio() {
        this.frente = null;
        this.fin = null;
        this.cantidad = 0;
        this.cerrada = false;
        this.totalEncolados = 0;
    }

    /**
     * Productor (Semanas 5 y 10): Agrega un documento al final de la cola en
     * O(1) sin ciclos y despierta al hilo consumidor con notifyAll().
     */
    public synchronized void encolar(Documento d) {
        if (cerrada) {
            throw new IllegalStateException("La cola de envio ya fue cerrada");
        }
        NodoDoc nuevo = new NodoDoc(d);
        if (frente == null) {
            frente = nuevo;
            fin = nuevo;
        } else {
            fin.setSiguiente(nuevo);
            fin = nuevo;
        }
        cantidad++;
        totalEncolados++;
        notifyAll();
    }

    /**
     * Retira y devuelve el documento del frente de la cola, o null si está
     * vacía. Limpia la referencia fin cuando sale el último elemento (Sección
     * 2.4).
     */
    public synchronized Documento desencolar() {
        if (frente == null) {
            return null;
        }
        Documento d = frente.getDato();
        frente = frente.getSiguiente();

        if (frente == null) {
            fin = null;
        }

        cantidad--;
        return d;
    }

    /**
     * Consumidor bloqueante (Semana 10 / Video 4): Espera con wait() mientras
     * la cola esté vacía y abierta. Si la cola se cierra, termina de entregar
     * los pendientes y devuelve null para finalizar el hilo de forma
     * controlada.
     */
    public synchronized Documento esperarYDesencolar() throws InterruptedException {
        while (frente == null && !cerrada) {
            wait();
        }
        if (frente == null && cerrada) {
            return null;
        }
        return desencolar();
    }

    /**
     * Cierra la cola de forma controlada y despierta al consumidor (Video 4).
     */
    public synchronized void cerrar() {
        this.cerrada = true;
        notifyAll();
    }

    public synchronized boolean isCerrada() {
        return cerrada;
    }

    public synchronized int getTotalEncolados() {
        return totalEncolados;
    }

    public synchronized Documento verFrente() {
        if (frente == null) {
            return null;
        }
        return frente.getDato();
    }

    public synchronized boolean estaVacia() {
        return frente == null;
    }

    public synchronized int tamaño() {
        return cantidad;
    }

    public synchronized int tamano() {
        return cantidad;
    }

    public synchronized int getCantidad() {
        return cantidad;
    }

    /**
     * Entrega 2: devuelve un documento al FRENTE de la cola cuando su envío
     * falló por la red. Va al frente (no al final) para respetar el orden de
     * emisión: el central debe recibir los documentos en el orden en que se
     * cerraron. Se permite aunque la cola esté cerrada, porque no es un
     * documento nuevo sino uno que ya estaba pendiente.
     */
    public synchronized void devolverAlFrente(Documento d) {
        NodoDoc nuevo = new NodoDoc(d);
        nuevo.setSiguiente(frente);
        frente = nuevo;
        if (fin == null) {
            fin = nuevo;
        }
        cantidad++;
        notifyAll();
    }

    /**
     * Pausa del consumidor antes de reintentar un envío. Usa wait(ms) sobre el
     * monitor de la cola (no Thread.sleep) para que cerrar() o un encolar()
     * nuevo lo despierten de inmediato.
     */
    public synchronized void esperarAntesDeReintentar(long ms) throws InterruptedException {
        if (!cerrada) {
            wait(ms);
        }
    }

    /**
     * Números de los documentos pendientes, del frente al final.
     */
    public synchronized String listarPendientes() {
        StringBuilder sb = new StringBuilder();
        NodoDoc actual = frente;
        while (actual != null) {
            if (sb.length() > 0) {
                sb.append(", ");
            }
            sb.append(actual.getDato().getNumero());
            actual = actual.getSiguiente();
        }
        return sb.length() == 0 ? "(ninguno)" : sb.toString();
    }
}
