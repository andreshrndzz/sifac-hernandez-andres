package sifac.comun.estructuras;

/**
 * Lista enlazada simple propia que almacena la cadena cronológica de estados
 * por los que pasa un Documento (Semanas 3 y 4).
 * Crece por el final para conservar el orden histórico sin borrar estados previos.
 *
 * Corrección de la Entrega 1 (acceso compartido entre hilos):
 * el hilo consumidor de la cola de envío agrega estados (ENVIADO, REINTENTO...)
 * mientras el hilo del menú recorre la misma cadena para mostrarla. Todos los
 * métodos que leen o escriben los nodos son synchronized sobre el mismo monitor
 * (this), de modo que un recorrido nunca observa un enlace a medio escribir y
 * cantidad/cola siempre coinciden con los nodos reales.
 * Por la misma razón ya no se expone el nodo cabeza hacia afuera: quien lo
 * recibiera podría recorrer la cadena sin tomar el monitor.
 */
public class HistorialEstados {

    private NodoEstado cabeza;
    private NodoEstado cola; // referencia al último nodo: inserción en O(1)
    private int cantidad;

    public HistorialEstados() {
        this.cabeza = null;
        this.cola = null;
        this.cantidad = 0;
    }

    /**
     * Registra un nuevo estado al final de la cadena de nodos.
     *
     * @param nuevoEstado nombre del estado (ej. ABIERTO, CERRADO, PENDIENTE_ENVIO, ENVIADO)
     */
    public synchronized void registrarEstado(String nuevoEstado) {
        if (nuevoEstado == null || nuevoEstado.trim().isEmpty()) {
            throw new IllegalArgumentException("El estado no puede ser vacio");
        }
        NodoEstado nuevo = new NodoEstado(nuevoEstado.trim());
        if (cabeza == null) {
            cabeza = nuevo;
        } else {
            cola.setSiguiente(nuevo);
        }
        cola = nuevo;
        cantidad++;
    }

    /**
     * Devuelve el último estado registrado en la cadena, o "SIN ESTADO" si está vacía.
     */
    public synchronized String getEstadoActual() {
        if (cola == null) {
            return "SIN ESTADO";
        }
        return cola.getEstado();
    }

    /**
     * Indica si el estado aparece en algún punto de la cadena.
     */
    public synchronized boolean contiene(String estado) {
        NodoEstado actual = cabeza;
        while (actual != null) {
            if (actual.getEstado().equals(estado)) {
                return true;
            }
            actual = actual.getSiguiente();
        }
        return false;
    }

    /**
     * Recorre la cadena con una referencia auxiliar sin mover la cabeza
     * y devuelve la representación textual de todos los estados.
     */
    public synchronized String verHistorial() {
        if (cabeza == null) {
            return "SIN ESTADO";
        }
        StringBuilder sb = new StringBuilder();
        NodoEstado actual = cabeza;
        while (actual != null) {
            sb.append(actual.getEstado());
            if (actual.getSiguiente() != null) {
                sb.append(" -> ");
            }
            actual = actual.getSiguiente();
        }
        return sb.toString();
    }

    /**
     * Igual que verHistorial pero con la hora de cada cambio de estado.
     */
    public synchronized String verHistorialDetallado() {
        StringBuilder sb = new StringBuilder();
        NodoEstado actual = cabeza;
        while (actual != null) {
            sb.append("   ").append(actual).append(System.lineSeparator());
            actual = actual.getSiguiente();
        }
        return sb.toString();
    }

    public synchronized int getCantidad() {
        return cantidad;
    }
}
